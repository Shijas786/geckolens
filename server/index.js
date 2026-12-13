import cors from 'cors'
import dotenv from 'dotenv'
import express from 'express'
import { fileURLToPath, pathToFileURL } from 'node:url'

const ATTRIBUTION = 'Powered by CoinGecko API'
const GECKO = 'https://api.geckoterminal.com/api/v2'
const COINGECKO = 'https://api.coingecko.com/api/v3'
const PRO = 'https://pro-api.coingecko.com/api/v3'
const SOLANA_RPC = 'https://api.mainnet-beta.solana.com'
const JUPITER = 'https://lite-api.jup.ag/swap/v1/quote'
const DEX = 'https://api.dexscreener.com'
const RUGCHECK = 'https://api.rugcheck.xyz/v1/tokens/'
const TOKEN_LIST = 'https://tokens.coingecko.com/solana/all.json'
const TOKEN_2022 = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb'
const TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA'
const SGT_GROUP = 'GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te'
const SKR = 'SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3'
const BASE58 = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz'
const U64_MAX = 2n ** 64n - 1n
const POOL_INCLUDE = 'base_token,quote_token,dex'
const CACHE_TTL_MS = 30_000
const STALE_TTL_MS = 10 * 60_000
const MAX_CACHE_ENTRIES = 500
const RWA_ASSETS = [
  { mint: 'A1KLoBrKBde8Ty9qtNQUtq3C2ortoC3u7twggz7sEto6', referenceId: 'ondo-us-dollar-yield', category: 'Treasury' },
  { mint: 'AymATz4TCL9sWNEEV9Kvyz45CHVhDZ6kUgjTJPzLpU9P', referenceId: 'tether-gold', category: 'Commodity' },
  { mint: 'XsoCS1TfEyfFhfvj8EtZ528L3CaKBDBRqRapnBbDF2W', referenceId: 'sp500-xstock', category: 'Equities' },
]

class ApiError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

function isAddress(value) {
  if (typeof value !== 'string' || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(value)) return false
  let decoded = 0n
  for (const char of value) decoded = decoded * 58n + BigInt(BASE58.indexOf(char))
  const leadingZeroes = value.match(/^1*/)[0].length
  const bytes = decoded === 0n ? 0 : Math.ceil(decoded.toString(16).length / 2)
  return leadingZeroes + bytes === 32
}

function requireAddress(value, label) {
  if (!isAddress(value)) throw new ApiError(400, `Invalid Solana ${label}.`)
  return value
}

function numberOrNull(value) {
  if (typeof value !== 'number' && (typeof value !== 'string' || value.trim() === '')) return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

function bigIntOrNull(value) {
  return typeof value === 'string' && /^\d+$/.test(value) ? BigInt(value) : null
}

function tokenMint(relation) {
  return relation?.id?.startsWith('solana_') ? relation.id.slice(7) : null
}

function normalizePools(payload) {
  if (!Array.isArray(payload.data)) throw new ApiError(503, 'Pool data is temporarily unavailable.')
  const includes = new Map((payload.included ?? []).map(item => [item.id, item.attributes]))
  return payload.data.filter(pool => pool.id?.startsWith('solana_')).map(pool => {
    const a = pool.attributes
    const base = pool.relationships?.base_token?.data
    const dex = pool.relationships?.dex?.data
    const token = includes.get(base?.id)
    return {
      poolAddress: a.address,
      mint: token?.address ?? tokenMint(base),
      symbol: token?.symbol ?? null,
      name: token?.name ?? a.name,
      imageUrl: token?.image_url ?? null,
      priceUsd: numberOrNull(a.base_token_price_usd),
      priceChange24h: numberOrNull(a.price_change_percentage?.h24),
      volume24h: numberOrNull(a.volume_usd?.h24),
      liquidityUsd: numberOrNull(a.reserve_in_usd),
      fdvUsd: numberOrNull(a.fdv_usd),
      buys24h: numberOrNull(a.transactions?.h24?.buys),
      sells24h: numberOrNull(a.transactions?.h24?.sells),
      poolCreatedAt: a.pool_created_at ?? null,
      dexName: includes.get(dex?.id)?.name ?? dex?.id ?? null,
      attribution: ATTRIBUTION,
    }
  })
}

function topPools(payload, token) {
  const included = new Map((payload.included ?? []).map(item => [item.id, item]))
  return (token.relationships?.top_pools?.data ?? []).map(relation => {
    const pool = included.get(relation.id)
    const a = pool?.attributes
    const address = a?.address ?? tokenMint(relation)
    const mint = token.attributes.address
    const isBase = tokenMint(pool?.relationships?.base_token?.data) === mint
    return {
      poolAddress: address,
      name: a?.name ?? null,
      dexName: pool?.relationships?.dex?.data?.id ?? null,
      liquidityUsd: numberOrNull(a?.reserve_in_usd),
      priceChange24h: isBase ? numberOrNull(a?.price_change_percentage?.h24) : null,
      volume24h: numberOrNull(a?.volume_usd?.h24),
      poolCreatedAt: a?.pool_created_at ?? null,
      buys24h: numberOrNull(isBase ? a?.transactions?.h24?.buys : a?.transactions?.h24?.sells),
      sells24h: numberOrNull(isBase ? a?.transactions?.h24?.sells : a?.transactions?.h24?.buys),
    }
  }).filter(pool => isAddress(pool.poolAddress))
}

function audit({ mintAuthority, freezeAuthority, top10HolderPct, liquidityUsd }) {
  // Mint and freeze authorities are facts, not verdicts: regulated tokens like
  // USDC carry both by design. They weigh on the score in proportion to how
  // trapped a holder would be, so deep-liquidity tokens keep a high score while
  // thin tokens with active permissions are penalized hard.
  const riskFactors = []
  let safetyScore = 100
  function check(condition, penalty, reason) {
    if (condition) {
      safetyScore -= penalty
      riskFactors.push(reason)
    }
  }
  const shallow = liquidityUsd === null || liquidityUsd < 100_000
  const dust = liquidityUsd !== null && liquidityUsd < 10_000
  if (Boolean(mintAuthority)) {
    riskFactors.push('Mint authority can issue additional tokens.')
    if (dust) check(true, 20, 'With liquidity this thin, new supply would be hard to exit around.')
    else if (shallow) check(true, 10, 'Mint authority matters more while liquidity is limited.')
  }
  if (Boolean(freezeAuthority)) {
    riskFactors.push('Freeze authority can freeze token accounts.')
    if (dust) check(true, 15, 'With liquidity this thin, a freeze could trap a position.')
    else if (shallow) check(true, 8, 'Freeze authority matters more while liquidity is limited.')
  }
  check(mintAuthority === undefined, 15, 'Mint authority could not be verified.')
  check(freezeAuthority === undefined, 15, 'Freeze authority could not be verified.')
  check(top10HolderPct === null, 15, 'Largest-token-account concentration could not be verified.')
  check(top10HolderPct !== null && top10HolderPct >= 50, 25, 'The 10 largest token accounts hold at least half the supply.')
  check(top10HolderPct !== null && top10HolderPct >= 25 && top10HolderPct < 50, 12, 'The 10 largest token accounts hold at least a quarter of the supply.')
  check(liquidityUsd === null, 10, 'Pool liquidity could not be verified.')
  check(liquidityUsd !== null && liquidityUsd < 10_000, 25, 'Reported liquidity is below $10,000.')
  check(liquidityUsd !== null && liquidityUsd >= 10_000 && liquidityUsd < 100_000, 10, 'Reported liquidity is below $100,000.')
  if (liquidityUsd === null || dust || top10HolderPct === null || top10HolderPct >= 25 ||
      mintAuthority === undefined || freezeAuthority === undefined) safetyScore = Math.min(74, safetyScore)
  safetyScore = Math.max(0, safetyScore)
  return { safetyScore, riskLevel: safetyScore >= 75 ? 'SAFE' : safetyScore >= 45 ? 'CAUTION' : 'HIGH_RISK', riskFactors }
}

function holderShares(largest, supply) {
  const total = bigIntOrNull(supply)
  if (!Array.isArray(largest) || !largest.length || total === null || total === 0n) return null
  const accounts = largest.slice(0, 10)
  if (accounts.some(account => bigIntOrNull(account.amount) === null)) return null
  const shares = accounts.map(account => {
    const amount = BigInt(account.amount)
    return amount <= total ? {
      address: isAddress(account.address) ? account.address : null,
      amount: account.amount,
      pct: Number(amount * 1_000_000n / total) / 10_000,
    } : null
  })
  if (shares.includes(null)) return null
  const sum = shares.reduce((totalShare, account) => totalShare + account.pct, 0)
  return sum <= 100 ? shares : null
}

function reportedHolders(report) {
  if (!Array.isArray(report?.topHolders) || report.topHolders.length < 10) return null
  const accounts = report.topHolders.slice(0, 10)
  if (new Set(accounts.map(a => a.address)).size !== 10 ||
      accounts.some(a => !isAddress(a.address) || !Number.isFinite(a.pct) || a.pct < 0)) return null
  const sum = accounts.reduce((total, a) => total + a.pct, 0)
  return sum <= 100 ? accounts.map(a => ({ address: a.address, amount: null, pct: a.pct })) : null
}

function technicalAnalysis(candles) {
  if (!Array.isArray(candles) || candles.length < 6) return null
  const first = candles[0].close
  const last = candles[candles.length - 1].close
  const support = Math.min(...candles.map(candle => candle.low))
  const resistance = Math.max(...candles.map(candle => candle.high))
  if (!(first > 0 && last > 0 && support > 0 && resistance >= support)) return null
  const returns = candles.slice(1).map((candle, index) => (candle.close / candles[index].close - 1) * 100)
    .filter(value => Number.isFinite(value))
  const variance = returns.reduce((total, value) => total + value ** 2, 0) / Math.max(1, returns.length)
  const trendPct = (last / first - 1) * 100
  return {
    trendPct,
    volatilityPct: Math.sqrt(variance),
    support,
    resistance,
    rangePosition: resistance === support ? 50 : Math.max(0, Math.min(100, (last - support) / (resistance - support) * 100)),
    bias: trendPct >= 2 ? 'RISING' : trendPct <= -2 ? 'FALLING' : 'FLAT',
    candles: candles.length,
  }
}

function secondaryPools(pairs, mint) {
  return pairs.filter(p => p.chainId === 'solana' && isAddress(p.baseToken?.address) &&
    (!mint || p.baseToken.address === mint) && isAddress(p.pairAddress) && p.priceUsd > 0)
    .map(p => ({
      mint: p.baseToken.address, name: p.baseToken.name, symbol: p.baseToken.symbol,
      poolAddress: p.pairAddress, dexName: p.dexId, imageUrl: p.info?.imageUrl ?? null,
      priceUsd: numberOrNull(p.priceUsd), priceChange24h: numberOrNull(p.priceChange?.h24),
      liquidityUsd: numberOrNull(p.liquidity?.usd), volume24h: numberOrNull(p.volume?.h24),
      buys24h: numberOrNull(p.txns?.h24?.buys), sells24h: numberOrNull(p.txns?.h24?.sells),
      poolCreatedAt: Number.isSafeInteger(p.pairCreatedAt) ? new Date(p.pairCreatedAt).toISOString() : null,
      source: 'DEX Screener',
    })).sort((a, b) => b.liquidityUsd - a.liquidityUsd)
}

function estimateOutput(amount, input, output) {
  const inPrice = numberOrNull(input?.price_usd)
  const outPrice = numberOrNull(output?.price_usd)
  const inDecimals = input?.decimals
  const outDecimals = output?.decimals
  if (!(inPrice > 0 && outPrice > 0) ||
      ![inDecimals, outDecimals].every(n => Number.isInteger(n) && n >= 0 && n <= 255)) return null
  function fraction(price) {
    const [coefficient, exponent = '0'] = price.toExponential().split('e')
    const [integer, decimals = ''] = coefficient.split('.')
    const scale = BigInt(exponent) - BigInt(decimals.length)
    const value = BigInt(integer + decimals)
    return scale < 0n ? [value, 10n ** -scale] : [value * 10n ** scale, 1n]
  }
  const [inputNumerator, inputDenominator] = fraction(inPrice)
  const [outputNumerator, outputDenominator] = fraction(outPrice)
  const units = amount * inputNumerator * outputDenominator * 10n ** BigInt(outDecimals) /
    (inputDenominator * outputNumerator * 10n ** BigInt(inDecimals))
  return units > 0n && units <= U64_MAX ? units.toString() : null
}

function makeCache(now, ttl = CACHE_TTL_MS, staleTtl = STALE_TTL_MS) {
  const entries = new Map()
  return async function cached(key, load, allowStale) {
    const previous = entries.get(key)
    if (previous?.data !== undefined && now() - previous.updatedAt < ttl) {
      return { data: previous.data, state: 'HIT' }
    }
    if (previous?.loading) return previous.loading
    const loading = Promise.resolve().then(load).then(data => {
      entries.set(key, { data, updatedAt: now() })
      if (entries.size > MAX_CACHE_ENTRIES) entries.delete(entries.keys().next().value)
      return { data, state: 'MISS' }
    }).catch(error => {
      if (allowStale && previous?.data !== undefined && error.status !== 404 && now() - previous.updatedAt < staleTtl) {
        entries.set(key, previous)
        return { data: previous.data, state: 'STALE' }
      }
      entries.delete(key)
      throw error
    })
    entries.set(key, { ...previous, loading })
    if (entries.size > MAX_CACHE_ENTRIES) entries.delete(entries.keys().next().value)
    return loading
  }
}

export function createApp({ fetchImpl = globalThis.fetch, apiKey = '', demoApiKey = '', rpcUrl = SOLANA_RPC, now = Date.now } = {}) {
  const app = express()
  app.disable('x-powered-by')
  app.use(cors({ exposedHeaders: ['X-Geckolens-Cache'] }))
  const cached = makeCache(now)
  const registry = makeCache(now, 3_600_000, 86_400_000)
  let rpcId = 0

  async function request(base, path, query, options) {
    const url = new URL(base + path)
    for (const [key, value] of Object.entries(query ?? {})) url.searchParams.set(key, value)
    const response = await fetchImpl(url, { ...options, signal: AbortSignal.timeout(6_000) })
    if (!response.ok) throw new ApiError(response.status === 404 ? 404 : 503, 'Upstream data is temporarily unavailable.')
    const data = await response.json()
    if (data.errors?.length || data.status?.error_code || data.error) {
      throw new ApiError(503, 'Upstream data is temporarily unavailable.')
    }
    return data
  }

  async function coinGecko(path, query, onchain = false) {
    if (apiKey || demoApiKey) {
      const base = apiKey ? PRO : COINGECKO
      const headers = apiKey ? { 'x-cg-pro-api-key': apiKey } : { 'x-cg-demo-api-key': demoApiKey }
      try {
        return await request(base, onchain ? '/onchain' + path : path, query, { headers, redirect: 'error' })
      } catch {
        return request(onchain ? GECKO : COINGECKO, path, query)
      }
    }
    return request(onchain ? GECKO : COINGECKO, path, query)
  }

  const onchain = (path, query) => coinGecko(path, query, true)

  function tokenList() {
    return registry('solana', async () => {
      const { tokens } = await request(TOKEN_LIST, '')
      if (!tokens?.length) throw new ApiError(503, 'Token list unavailable.')
      return tokens.filter(t => typeof t.symbol === 'string' && isAddress(t.address))
    }, true)
  }

  async function lookupMint(mint, symbol, list) {
    const { data, state } = list ?? await tokenList()
    const normalize = s => s.normalize('NFKC').trim().toUpperCase()
    const exact = data.find(t => t.address === mint)
    const ticker = normalize(exact?.symbol || symbol || '')
    const others = ticker ? data.filter(t => t.address !== mint && normalize(t.symbol) === ticker) : []
    const matches = others.slice(0, 3)
    if (exact) matches.unshift(exact)
    return {
      status: exact ? 'LISTED' : others.length ? 'DIFFERENT_MINT' : 'UNLISTED',
      matches: matches.map(t => ({ mint: t.address, name: t.name, symbol: t.symbol })),
      stale: state === 'STALE',
    }
  }

  async function rpc(method, params) {
    const result = await request(rpcUrl, '', undefined, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: ++rpcId, method, params }),
    })
    if (!result.result) throw new ApiError(503, 'Solana RPC is temporarily unavailable.')
    return result.result.value
  }

  async function optionally(promise) {
    try {
      return await promise
    } catch {
      return null
    }
  }

  function get(path, keyAndLoad, { allowStale = true } = {}) {
    app.get('/api/solana/' + path, async (req, res) => {
      const [key, load] = keyAndLoad(req)
      const { data, state } = await cached(key, load, allowStale)
      res.set('X-Geckolens-Cache', state).set('Cache-Control', 'no-cache').json(data)
    })
  }

  app.get('/health', (_req, res) => res.json({
    ok: true,
    attribution: ATTRIBUTION,
    commit: process.env.RAILWAY_GIT_COMMIT_SHA ?? null,
  }))
  app.get('/.well-known/assetlinks.json', (_req, res) => res.json([{
    relation: ['delegate_permission/common.handle_all_urls'],
    target: {
      namespace: 'android_app', package_name: 'com.geckolens',
      sha256_cert_fingerprints: ['13:7D:A1:DC:49:EA:9A:E3:22:99:76:11:B4:97:A4:C2:92:B9:13:02:55:08:BD:9D:FA:47:DF:CE:36:C6:0C:4B'],
    },
  }]))
  const verifier = '/node_modules/@noble/ed25519/index.js'
  app.get(verifier, (_, res) => res.sendFile(fileURLToPath(new URL('.' + verifier, import.meta.url))))
  app.use(express.static(fileURLToPath(new URL('./public', import.meta.url))))

  get('mint-profile/:mint', req => {
    const mint = requireAddress(req.params.mint, 'mint')
    return ['mint-profile:' + mint, async () => {
      const response = await onchain(`/networks/solana/tokens/${mint}/info`)
      const info = response?.data?.attributes
      if (info?.address !== mint) throw new ApiError(503, 'Mint profile unavailable.')
      const holders = info.holders
      const site = Array.isArray(info.websites) ? info.websites[0] : null
      const url = typeof site === 'string' && URL.canParse(site) ? new URL(site) : null
      const count = numberOrNull(holders?.count)
      const share = numberOrNull(holders?.distribution_percentage?.top_10)
      return {
        mint, attribution: ATTRIBUTION,
        domain: url?.protocol === 'https:' ? url.hostname.replace(/^www\./, '') : null,
        holders: Number.isSafeInteger(count) && count >= 0 ? count : null,
        top10Pct: share !== null && share >= 0 && share <= 100 ? share : null,
      }
    }]
  }, { allowStale: false })

  for (const [route, resource] of [['trending', 'trending_pools'], ['new-pools', 'new_pools']]) {
    get(route, () => [route, async () =>
      normalizePools(await onchain('/networks/solana/' + resource, { include: POOL_INCLUDE }))])
  }

  get('search', req => {
    if (typeof req.query.q !== 'string' || req.query.q.trim().length === 0 || req.query.q.trim().length > 100) {
      throw new ApiError(400, 'Provide a search query between 1 and 100 characters.')
    }
    const query = req.query.q.trim()
    return ['search:' + query, async () => {
      const result = await optionally(onchain('/search/pools', { query, network: 'solana', include: POOL_INCLUDE }))
      if (result) return normalizePools(result)
      return secondaryPools((await request(DEX, '/latest/dex/search', { q: query })).pairs ?? [])
    }]
  })

  get('rwa', () => ['rwa', async () => {
    const [markets, references] = await Promise.all([
      optionally(onchain('/networks/solana/tokens/multi/' + RWA_ASSETS.map(asset => asset.mint).join(','), { include: 'top_pools' })),
      optionally(coinGecko('/simple/price', { ids: RWA_ASSETS.map(asset => asset.referenceId).join(','), vs_currencies: 'usd' })),
    ])
    if (!markets) {
      const prices = await request('https://api.jup.ag', '/tokens/v2/search', { query: RWA_ASSETS.map(a => a.mint).join(',') })
      return RWA_ASSETS.flatMap(({ mint, category, referenceId }) => {
        const token = prices.find(p => p.id === mint)
        if (!token) return []
        const priceUsd = numberOrNull(token.usdPrice)
        const referencePriceUsd = numberOrNull(references?.[referenceId]?.usd)
        return [{
          mint, category, name: token.name, symbol: token.symbol, priceUsd, referencePriceUsd,
          imageUrl: token.icon ?? null,
          spreadPct: priceUsd !== null && referencePriceUsd > 0 ? (priceUsd / referencePriceUsd - 1) * 100 : null,
          priceChange24h: numberOrNull(token.stats24h?.priceChange), liquidityUsd: numberOrNull(token.liquidity),
          source: 'Jupiter', attribution: ATTRIBUTION,
        }]
      })
    }
    if (!Array.isArray(markets.data)) throw new ApiError(503, 'RWA market data is temporarily unavailable.')
    const tokens = new Map(markets.data.map(token => [token.attributes.address, token]))
    return RWA_ASSETS.flatMap(({ mint, category, referenceId }) => {
      const token = tokens.get(mint)
      if (!token) return []
      const a = token.attributes
      const pool = topPools(markets, token)[0]
      const priceUsd = numberOrNull(a.price_usd)
      const referencePriceUsd = numberOrNull(references?.[referenceId]?.usd)
      return [{
        symbol: a.symbol, name: a.name, mint, category, priceUsd, referencePriceUsd,
        imageUrl: a.image_url ?? null,
        spreadPct: priceUsd !== null && referencePriceUsd > 0 ? (priceUsd / referencePriceUsd - 1) * 100 : null,
        priceChange24h: pool?.priceChange24h ?? null,
        liquidityUsd: numberOrNull(a.total_reserve_in_usd),
        attribution: ATTRIBUTION,
      }]
    })
  }])

  get('token/:mint', req => {
    const mint = requireAddress(req.params.mint, 'mint')
    return ['token:' + mint, async () => {
      let a, pools, source = 'CoinGecko'
      try {
        const payload = await onchain('/networks/solana/tokens/' + mint, { include: 'top_pools' })
        a = payload.data?.attributes
        if (a?.address !== mint) throw new ApiError(404, 'Token not found.')
        pools = topPools(payload, payload.data)
      } catch (error) {
        if (error.status === 404) throw new ApiError(404, 'Token not found.')
        const [prices, pairs] = await Promise.all([
          optionally(coinGecko('/simple/token_price/solana', { contract_addresses: mint, vs_currencies: 'usd' })),
          request(DEX, '/tokens/v1/solana/' + mint),
        ])
        pools = secondaryPools(pairs, mint)
        if (!pools.length) throw error
        const price = numberOrNull(prices?.[mint]?.usd)
        source = price > 0 ? 'CoinGecko + DEX Screener' : 'DEX Screener'
        a = { ...pools[0], price_usd: price > 0 ? price : pools[0].priceUsd, image_url: pools[0].imageUrl }
      }
      const pool = pools[0]
      const poolPath = pool && '/networks/solana/pools/' + pool.poolAddress
      const [candles, tradeData, mintAccount, largest, identity] = await Promise.all([
        poolPath ? optionally(onchain(poolPath + '/ohlcv/hour', { aggregate: '1', limit: '24', token: mint })) : null,
        poolPath ? optionally(onchain(poolPath + '/trades')) : null,
        optionally(rpc('getAccountInfo', [mint, { encoding: 'jsonParsed' }])),
        optionally(rpc('getTokenLargestAccounts', [mint])),
        optionally(lookupMint(mint, a.symbol)),
      ])
      const parsed = mintAccount?.data?.parsed
      const info = parsed?.type === 'mint' ? parsed.info : undefined
      const onchainHolders = holderShares(largest, info?.supply)
      const report = onchainHolders === null ? await optionally(request(RUGCHECK, mint + '/report')) : null
      const verifiedReport = report?.mint === mint && report.token?.isInitialized === true ? report : null
      const mintInfo = info ?? verifiedReport?.token
      const { mintAuthority, freezeAuthority } = mintInfo ?? {}
      const holderAccounts = onchainHolders ?? reportedHolders(verifiedReport)
      const top10HolderPct = holderAccounts?.reduce((total, account) => total + account.pct, 0) ?? null
      const liquidityUsd = pool?.liquidityUsd ?? numberOrNull(a.total_reserve_in_usd)
      const score = audit({ mintAuthority, freezeAuthority, top10HolderPct, liquidityUsd })
      if (identity?.status === 'DIFFERENT_MINT') {
        score.riskFactors.unshift('A different mint uses this ticker on CoinGecko. Compare both addresses.')
        score.safetyScore = Math.min(74, score.safetyScore)
        if (score.riskLevel === 'SAFE') score.riskLevel = 'CAUTION'
      }
      const ohlcv = (candles?.data?.attributes?.ohlcv_list ?? [])
        .map(([timestamp, open, high, low, close, volume]) => ({ timestamp, open, high, low, close, volume }))
        .sort((a, b) => a.timestamp - b.timestamp)
      return {
        mint, name: a.name, symbol: a.symbol, imageUrl: a.image_url ?? null,
        source, checksSource: verifiedReport ? 'Solana + RugCheck' : 'Solana RPC',
        decimals: mintInfo?.decimals ?? a.decimals, priceUsd: numberOrNull(a.price_usd),
        priceChange24h: pool?.priceChange24h ?? null, volume24h: numberOrNull(a.volume_usd?.h24 ?? pool?.volume24h),
        liquidityUsd, fdvUsd: numberOrNull(a.fdv_usd), topPools: pools,
        ohlcv,
        technical: technicalAnalysis(ohlcv),
        recentTrades: (tradeData?.data ?? []).map(({ attributes: trade }) => ({
          txHash: trade.tx_hash, kind: trade.kind, timestamp: trade.block_timestamp,
          volumeUsd: numberOrNull(trade.volume_in_usd),
          priceUsd: numberOrNull(trade.from_token_address === mint ? trade.price_from_in_usd : trade.price_to_in_usd),
        })),
        mintAuthority: mintAuthority ?? null, freezeAuthority: freezeAuthority ?? null,
        authoritiesVerified: mintAuthority !== undefined && freezeAuthority !== undefined,
        top10HolderPct,
        topHolders: holderAccounts,
        identity, ...score,
        attribution: ATTRIBUTION,
      }
    }]
  })

  get('quote', req => {
    const inputMint = requireAddress(req.query.inputMint, 'input mint')
    const outputMint = requireAddress(req.query.outputMint, 'output mint')
    const { amount } = req.query
    if (inputMint === outputMint || typeof amount !== 'string' || !/^[1-9]\d{0,19}$/.test(amount) || BigInt(amount) > U64_MAX) {
      throw new ApiError(400, 'Use different mints and a positive integer amount in base units.')
    }
    return [`quote:${inputMint}:${outputMint}:${amount}`, async () => {
      const quote = await optionally(request(JUPITER, '', { inputMint, outputMint, amount }))
      if (bigIntOrNull(quote?.outAmount) > 0n) {
        return { ...quote, source: 'Jupiter', isEstimate: false }
      }
      const payload = await onchain('/networks/solana/tokens/multi/' + inputMint + ',' + outputMint)
      const markets = new Map((payload.data ?? []).map(token => [token.attributes.address, token.attributes]))
      const outAmount = estimateOutput(BigInt(amount), markets.get(inputMint), markets.get(outputMint))
      if (outAmount === null) throw new ApiError(503, 'Neither a Jupiter quote nor a spot estimate is available.')
      return { inputMint, outputMint, inAmount: amount, outAmount, source: 'CoinGecko', isEstimate: true, attribution: ATTRIBUTION }
    }]
  }, { allowStale: false })

  get('fiat-rates', () => ['fiat-rates', async () => {
    const currencies = ['usd', 'eur', 'inr', 'gbp', 'jpy']
    const ids = ['solana', 'usd-coin']
    const rates = await coinGecko('/simple/price', { ids: ids.join(','), vs_currencies: currencies.join(',') })
    if (!ids.every(id => currencies.every(currency => numberOrNull(rates[id]?.[currency]) > 0))) {
      throw new ApiError(503, 'Fiat rates are temporarily unavailable.')
    }
    return { solana: rates.solana, 'usd-coin': rates['usd-coin'], attribution: ATTRIBUTION }
  }])

  get('wallet-prices', () => ['wallet-prices', async () => {
    const rates = await coinGecko('/simple/price', {
      ids: 'solana,seeker', vs_currencies: 'usd', include_24hr_change: 'true',
    })
    const market = id => {
      const price = numberOrNull(rates[id]?.usd)
      return price > 0 ? { price, change: numberOrNull(rates[id].usd_24h_change) } : null
    }
    return { sol: market('solana'), skr: market('seeker'), attribution: ATTRIBUTION }
  }], { allowStale: false })

  get('wallet/:address/sweep', req => {
    const owner = requireAddress(req.params.address, 'wallet address')
    return ['sweep:' + owner, async () => {
      const programs = [TOKEN_PROGRAM, TOKEN_2022]
      const accounts = await Promise.all(programs.map(programId =>
        rpc('getTokenAccountsByOwner', [owner, { programId }, { encoding: 'jsonParsed' }])))
      const balances = new Map()
      for (const [index, rows] of accounts.entries()) {
        if (!Array.isArray(rows)) throw new ApiError(503, 'Incomplete token accounts.')
        for (const { account } of rows) {
          const info = account?.data?.parsed?.info
          const amount = bigIntOrNull(info?.tokenAmount?.amount)
          const decimals = info?.tokenAmount?.decimals
          if (account?.owner !== programs[index] || info?.owner !== owner || !isAddress(info?.mint) ||
              amount === null || !Number.isInteger(decimals) || decimals < 0 || decimals > 255) {
            throw new ApiError(503, 'Unable to verify token account.')
          }
          if (!amount || !decimals) continue
          const old = balances.get(info.mint)
          const total = (old?.amount ?? 0n) + amount
          if (total > U64_MAX || (old && old.decimals !== decimals)) throw new ApiError(503, 'Invalid token balance.')
          const ui = Number(info.tokenAmount.uiAmountString)
          balances.set(info.mint, { amount: total, decimals, ui: (old?.ui ?? 0) + (Number.isFinite(ui) ? ui : NaN),
            frozen: old?.frozen === true || info.state === 'frozen' })
        }
      }
      if (!balances.size) return { owner, total: 0, holdings: [] }
      const mints = [...balances.keys()].slice(0, 30)
      const [list, prices] = await Promise.all([
        tokenList(), optionally(onchain('/networks/solana/tokens/multi/' + mints.join(','), { include: 'top_pools' })),
      ])
      const markets = new Map((prices?.data ?? []).map(({ attributes: a }) => [a.address, a]))
      const poolChanges = new Map()
      for (const pool of prices?.included ?? []) {
        const mint = pool.relationships?.base_token?.data?.id?.replace(/^solana_/, '')
        const change = numberOrNull(pool.attributes?.price_change_percentage?.h24)
        if (isAddress(mint) && change !== null && !poolChanges.has(mint)) poolChanges.set(mint, change)
      }
      const unknown = mints.filter(mint => !markets.has(mint) && !list.data.some(t => t.address === mint))
      if (unknown.length) {
        const pairs = await optionally(request(DEX, '/tokens/v1/solana/' + unknown.join(',')))
        for (const pair of Array.isArray(pairs) ? pairs : []) {
          const { address, symbol } = pair.baseToken ?? {}
          if (unknown.includes(address) && !markets.has(address)) markets.set(address, { symbol })
        }
      }
      const holdings = await Promise.all(mints.map(async mint => {
        const { amount, decimals, ui, frozen } = balances.get(mint)
        const raw = Number(amount) / 10 ** decimals
        const market = markets.get(mint)
        const symbol = market?.symbol
        const ticker = typeof symbol === 'string' ? symbol.trim() : ''
        const identity = await lookupMint(mint, ticker, list)
        const listed = identity.status === 'LISTED'
        const price = numberOrNull(market?.price_usd)
        return { mint, amount: amount.toString(), decimals, frozen,
          uiAmount: ui > 0 && Math.abs(ui - raw) > raw * 1e-9 ? ui : null,
          priceUsd: listed && price > 0 ? price : null,
          priceChange24h: listed ? numberOrNull(market?.price_change_percentage?.h24) ?? poolChanges.get(mint) ?? null : null,
          imageUrl: market?.image_url ?? null,
          symbol: listed ? identity.matches[0].symbol : ticker.slice(0, 20) || 'Unknown',
          status: listed || ticker ? identity.status : 'UNKNOWN' }
      }))
      holdings.sort((a,b) => Number(b.status === 'DIFFERENT_MINT') - Number(a.status === 'DIFFERENT_MINT'))
      return { owner, total: balances.size, holdings, stale: list.state === 'STALE', attribution: ATTRIBUTION }
    }]
  }, { allowStale: false })

  get('wallet/:address/seeker', req => {
    const owner = requireAddress(req.params.address, 'wallet address')
    return ['seeker:' + owner, async () => {
      const parsed = { encoding: 'jsonParsed' }
      const [lamports, token2022, skr] = await Promise.all([
        rpc('getBalance', [owner]),
        rpc('getTokenAccountsByOwner', [owner, { programId: TOKEN_2022 }, parsed]),
        rpc('getTokenAccountsByOwner', [owner, { mint: SKR }, parsed]),
      ])
      if (!Number.isFinite(lamports) || !Array.isArray(token2022) || !Array.isArray(skr)) {
        throw new ApiError(503, 'Wallet holdings are temporarily unavailable.')
      }
      const heldMints = [...new Set(token2022.flatMap(({ account }) => {
        const info = account.data?.parsed?.info
        return info?.tokenAmount?.amount === '1' && info.tokenAmount.decimals === 0 && isAddress(info.mint)
          ? [info.mint] : []
      }))]
      let hasSeekerGenesisToken = false
      for (let offset = 0; offset < heldMints.length && !hasSeekerGenesisToken; offset += 100) {
        const batch = heldMints.slice(offset, offset + 100)
        const accounts = await rpc('getMultipleAccounts', [batch, parsed])
        if (!Array.isArray(accounts)) throw new ApiError(503, 'Seeker ownership could not be verified.')
        hasSeekerGenesisToken = accounts.some((account, index) => {
          const mint = account?.data?.parsed
          if (account?.owner !== TOKEN_2022 || mint?.type !== 'mint') return false
          const extensions = new Map(mint.info.extensions?.map(extension => [extension.extension, extension.state]))
          const member = extensions.get('tokenGroupMember')
          return member?.mint === batch[index] && member.group === SGT_GROUP &&
            extensions.get('metadataPointer')?.metadataAddress === SGT_GROUP
        })
      }
      let skrBalance = 0
      let hasSkrToken = false
      for (const { account } of skr) {
        const amount = account.data?.parsed?.info?.tokenAmount
        const raw = bigIntOrNull(amount?.amount)
        if (raw === null || !Number.isInteger(amount.decimals)) {
          throw new ApiError(503, 'SKR holdings are temporarily unavailable.')
        }
        skrBalance += Number(raw) / 10 ** amount.decimals
        hasSkrToken ||= raw > 0n
      }
      return {
        solBalance: lamports / 1_000_000_000,
        hasSeekerGenesisToken, hasSkrToken, skrBalance,
        seekerTier: hasSeekerGenesisToken ? 'Seeker Verified' : 'Standard',
      }
    }]
  }, { allowStale: false })

  app.use((_req, res) => res.status(404).json({ error: 'Endpoint not found.' }))
  app.use((error, _req, res, _next) => {
    const status = error instanceof ApiError ? error.status : 503
    res.status(status).json({
      error: error instanceof ApiError ? error.message : 'Upstream data is temporarily unavailable.',
      attribution: ATTRIBUTION,
    })
  })
  return app
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  dotenv.config({ path: new URL('.env', import.meta.url), quiet: true })
  const port = Number(process.env.PORT || 8787)
  createApp({
    apiKey: process.env.COINGECKO_API_KEY?.trim(),
    demoApiKey: process.env.COINGECKO_DEMO_API_KEY?.trim(),
    rpcUrl: process.env.SOLANA_RPC_URL || SOLANA_RPC,
  })
    .listen(port, () => console.log(`GeckoLens API listening on port ${port}`))
}
