import cors from 'cors'
import dotenv from 'dotenv'
import express from 'express'
import { pathToFileURL } from 'node:url'

const ATTRIBUTION = 'Powered by CoinGecko API'
const GECKO = 'https://api.geckoterminal.com/api/v2'
const COINGECKO = 'https://api.coingecko.com/api/v3'
const PRO = 'https://pro-api.coingecko.com/api/v3'
const SOLANA_RPC = 'https://api.mainnet-beta.solana.com'
const JUPITER = 'https://lite-api.jup.ag/swap/v1/quote'
const TOKEN_2022 = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb'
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
  const riskFactors = []
  let safetyScore = 100
  function check(condition, penalty, reason) {
    if (condition) {
      safetyScore -= penalty
      riskFactors.push(reason)
    }
  }
  check(mintAuthority === undefined, 20, 'Mint authority could not be verified.')
  check(Boolean(mintAuthority), 25, 'Mint authority can issue additional tokens.')
  check(freezeAuthority === undefined, 15, 'Freeze authority could not be verified.')
  check(Boolean(freezeAuthority), 20, 'Freeze authority can freeze token accounts.')
  check(top10HolderPct === null, 26, 'Largest-token-account concentration could not be verified.')
  check(top10HolderPct !== null && top10HolderPct >= 50, 30, 'The 10 largest token accounts hold at least half the supply.')
  check(top10HolderPct !== null && top10HolderPct >= 25 && top10HolderPct < 50, 15, 'The 10 largest token accounts hold at least a quarter of the supply.')
  check(liquidityUsd === null, 15, 'Pool liquidity could not be verified.')
  check(liquidityUsd !== null && liquidityUsd < 10_000, 25, 'Reported liquidity is below $10,000.')
  safetyScore = Math.max(0, safetyScore)
  return { safetyScore, riskLevel: safetyScore >= 75 ? 'SAFE' : safetyScore >= 45 ? 'CAUTION' : 'HIGH_RISK', riskFactors }
}

function holderPercent(largest, supply) {
  const total = bigIntOrNull(supply)
  if (!Array.isArray(largest) || total === null || total === 0n) return null
  const amounts = largest.slice(0, 10).map(account => bigIntOrNull(account.amount))
  if (amounts.includes(null)) return null
  const sum = amounts.reduce((a, b) => a + b, 0n)
  return sum > total ? null : Number(sum * 1_000_000n / total) / 10_000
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

function makeCache(now) {
  const entries = new Map()
  return async function cached(key, load, allowStale) {
    const previous = entries.get(key)
    if (previous?.data !== undefined && now() - previous.updatedAt < CACHE_TTL_MS) {
      return { data: previous.data, state: 'HIT' }
    }
    if (previous?.loading) return previous.loading
    const loading = Promise.resolve().then(load).then(data => {
      entries.set(key, { data, updatedAt: now() })
      if (entries.size > MAX_CACHE_ENTRIES) entries.delete(entries.keys().next().value)
      return { data, state: 'MISS' }
    }).catch(error => {
      if (allowStale && previous?.data !== undefined && error.status !== 404 && now() - previous.updatedAt < STALE_TTL_MS) {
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

export function createApp({ fetchImpl = globalThis.fetch, apiKey = '', rpcUrl = SOLANA_RPC, now = Date.now } = {}) {
  const app = express()
  app.disable('x-powered-by')
  app.use(cors({ exposedHeaders: ['X-Geckolens-Cache'] }))
  const cached = makeCache(now)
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
    if (apiKey) {
      try {
        return await request(PRO, onchain ? '/onchain' + path : path, query, { headers: { 'x-cg-pro-api-key': apiKey } })
      } catch {
        return request(onchain ? GECKO : COINGECKO, path, query)
      }
    }
    return request(onchain ? GECKO : COINGECKO, path, query)
  }

  const onchain = (path, query) => coinGecko(path, query, true)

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

  app.get('/health', (_req, res) => res.json({ ok: true, attribution: ATTRIBUTION }))

  for (const [route, resource] of [['trending', 'trending_pools'], ['new-pools', 'new_pools']]) {
    get(route, () => [route, async () =>
      normalizePools(await onchain('/networks/solana/' + resource, { include: POOL_INCLUDE }))])
  }

  get('search', req => {
    if (typeof req.query.q !== 'string' || req.query.q.trim().length === 0 || req.query.q.trim().length > 100) {
      throw new ApiError(400, 'Provide a search query between 1 and 100 characters.')
    }
    const query = req.query.q.trim()
    return ['search:' + query, async () =>
      normalizePools(await onchain('/search/pools', { query, network: 'solana', include: POOL_INCLUDE }))]
  })

  get('rwa', () => ['rwa', async () => {
    const [markets, references] = await Promise.all([
      onchain('/networks/solana/tokens/multi/' + RWA_ASSETS.map(asset => asset.mint).join(','), { include: 'top_pools' }),
      optionally(coinGecko('/simple/price', { ids: RWA_ASSETS.map(asset => asset.referenceId).join(','), vs_currencies: 'usd' })),
    ])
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
      let payload
      try {
        payload = await onchain('/networks/solana/tokens/' + mint, { include: 'top_pools' })
      } catch (error) {
        if (error.status === 404) throw new ApiError(404, 'Token not found.')
        throw error
      }
      if (!payload.data?.attributes) throw new ApiError(404, 'Token not found.')
      const a = payload.data.attributes
      const pools = topPools(payload, payload.data)
      const pool = pools[0]
      const poolPath = pool && '/networks/solana/pools/' + pool.poolAddress
      const [candles, tradeData, mintAccount, largest] = await Promise.all([
        poolPath ? optionally(onchain(poolPath + '/ohlcv/hour', { aggregate: '1', limit: '24', token: mint })) : null,
        poolPath ? optionally(onchain(poolPath + '/trades')) : null,
        optionally(rpc('getAccountInfo', [mint, { encoding: 'jsonParsed' }])),
        optionally(rpc('getTokenLargestAccounts', [mint])),
      ])
      const parsed = mintAccount?.data?.parsed
      const mintInfo = parsed?.type === 'mint' ? parsed.info : undefined
      const { mintAuthority, freezeAuthority } = mintInfo ?? {}
      const top10HolderPct = holderPercent(largest, mintInfo?.supply)
      const liquidityUsd = pool?.liquidityUsd ?? numberOrNull(a.total_reserve_in_usd)
      return {
        mint, name: a.name, symbol: a.symbol, imageUrl: a.image_url ?? null,
        decimals: a.decimals, priceUsd: numberOrNull(a.price_usd),
        priceChange24h: pool?.priceChange24h ?? null, volume24h: numberOrNull(a.volume_usd?.h24),
        liquidityUsd, fdvUsd: numberOrNull(a.fdv_usd), topPools: pools,
        ohlcv: (candles?.data?.attributes?.ohlcv_list ?? [])
          .map(([timestamp, open, high, low, close, volume]) => ({ timestamp, open, high, low, close, volume }))
          .sort((a, b) => a.timestamp - b.timestamp),
        recentTrades: (tradeData?.data ?? []).map(({ attributes: trade }) => ({
          txHash: trade.tx_hash, kind: trade.kind, timestamp: trade.block_timestamp,
          volumeUsd: numberOrNull(trade.volume_in_usd),
          priceUsd: numberOrNull(trade.from_token_address === mint ? trade.price_from_in_usd : trade.price_to_in_usd),
        })),
        mintAuthority: mintAuthority ?? null, freezeAuthority: freezeAuthority ?? null,
        authoritiesVerified: mintAuthority !== undefined && freezeAuthority !== undefined,
        top10HolderPct,
        ...audit({ mintAuthority, freezeAuthority, top10HolderPct, liquidityUsd }),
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
  createApp({ apiKey: process.env.COINGECKO_API_KEY, rpcUrl: process.env.SOLANA_RPC_URL || SOLANA_RPC })
    .listen(port, () => console.log(`GeckoLens API listening on port ${port}`))
}
