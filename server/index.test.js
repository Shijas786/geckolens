import assert from 'node:assert/strict'
import { once } from 'node:events'
import { test } from 'node:test'
import { createApp } from './index.js'
import { verifyReceipt } from './public/receipt.js'

const BONK = 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263'
const SOL = 'So11111111111111111111111111111111111111112'
const USDC = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v'
const USDY = 'A1KLoBrKBde8Ty9qtNQUtq3C2ortoC3u7twggz7sEto6'
const POOL = 'AGXrswVDRoUf62UX9voTXv6TCGw6fBUEwDpyUd9YdZfD'
const SGT = '5mXbkqKz883aufhAsx3p5Z1NcvD2ppZbdTTznM6oUKLj'
const GROUP = 'GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te'
const TOKEN_2022 = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb'
test('sweep aggregates raw amounts per mint and flags a namesake, not the listed Bonk', async t => {
  const other = 'BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY'
  const get = await serve(t, (url, options) => {
    if (url.hostname === 'tokens.coingecko.com') return json({ tokens: [{ address: BONK, symbol: 'BONK' }] })
    if (url.pathname.includes('/multi/')) return json({ data: [
      token(other, { symbol: 'Bonk', price_usd: '20' }), token(BONK, { price_usd: '0.00004', price_change_percentage: { h24: '2.5' } }),
    ] })
    const [, { programId }] = JSON.parse(options.body).params
    const account = (mint, amount, decimals = 5, uiAmountString) => ({ account: { owner: programId, data: { parsed: { info: {
      owner: POOL, mint, tokenAmount: { amount, decimals, uiAmountString }, state: 'initialized',
    } } } } })
    return rpc(programId === TOKEN_2022 ? [account(other, '32', 5, '0.0016'), account(SGT, '1', 0)] :
      [account(BONK, '9007199254740992'), account(BONK, '3'), account(USDC, '0')])
  })
  const { body } = await get(ROUTE+'wallet/'+POOL+'/sweep')
  assert.equal(body.total, 2)
  assert.deepEqual(body.holdings.map(h => h.priceUsd), [null, 0.00004])
  assert.deepEqual(body.holdings.map(h => h.priceChange24h), [null, 2.5])
  assert.deepEqual(body.holdings.map(h => h.uiAmount), [0.0016, null])
  assert.deepEqual(body.holdings.map(h => [h.mint, h.status, h.amount]),
    [[other, 'DIFFERENT_MINT', '32'], [BONK, 'LISTED', '9007199254740995']])
})
test('wallet prices are independent of the wallet and missing quotes stay unknown', async t => {
  const get = await serve(t, url => {
    assert.equal(url.searchParams.get('ids'), 'solana,seeker')
    assert.equal(url.searchParams.get('include_24hr_change'), 'true')
    return json({ solana: { usd: 57.45, usd_24h_change: -1.03 } })
  })
  assert.deepEqual((await get(ROUTE + 'wallet-prices')).body,
    { sol: { price: 57.45, change: -1.03 }, skr: null, attribution: ATTRIBUTION })
})
const ATTRIBUTION = 'Powered by CoinGecko API'
const ROUTE = '/api/solana/'

test('receipt binds the mint, wallet and exact message to an Ed25519 signature', async () => {
  const keys = await crypto.subtle.generateKey('Ed25519', false, ['sign', 'verify'])
  const bytes = Buffer.from(await crypto.subtle.exportKey('raw', keys.publicKey))
  let n = BigInt('0x' + bytes.toString('hex'))
  let wallet = ''
  while (n) {
    wallet = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz'[Number(n % 58n)] + wallet
    n /= 58n
  }
  wallet = '1'.repeat(bytes.findIndex(x => x !== 0)) + wallet
  const time = '2026-12-13T11:00:00.123456Z'
  const message = `GeckoLens mint receipt v1\nChain: solana:mainnet\nWallet: ${wallet}\nMint: ${BONK}\nTime: ${time}\nI checked this address. Not an endorsement or transaction authorization.`
  const signature = Buffer.from(await crypto.subtle.sign('Ed25519', keys.privateKey, Buffer.from(message)))
  const fragment = text => Buffer.from(text).toString('base64url') + '.' + signature.toString('base64url')
  assert.deepEqual(await verifyReceipt(fragment(message)), {wallet, mint: BONK, time, message})
  await assert.rejects(verifyReceipt(fragment(message.replace(BONK, SOL))), /Invalid signature/)
  await assert.rejects(verifyReceipt(fragment(message.replace(wallet, USDC))), /Invalid signature/)
  await assert.rejects(verifyReceipt(fragment(message + 'extra')), /Unexpected message/)
  await assert.rejects(verifyReceipt(''), /Invalid receipt/)
})

const json = (data, status = 200) => Response.json(data, { status })
const rpc = value => json({ result: { value } })
const failed = () => json({}, 429)
const relation = mint => ({ id: 'solana_' + mint })
const quoteQuery = `inputMint=${SOL}&outputMint=${USDC}&amount=10000000`
const token = (mint, attrs = {}, pools = []) => ({
  attributes: { address: mint, name: 'Token', symbol: 'TKN', decimals: 6, ...attrs },
  relationships: { top_pools: { data: pools.map(relation) } },
})
const pool = mint => ({
  id: 'solana_' + POOL,
  attributes: {
    address: POOL, reserve_in_usd: '100000', base_token_price_usd: '1.15',
    price_change_percentage: { h24: '0.5' }, volume_usd: { h24: '150' },
    transactions: { h24: { buys: 3, sells: 5 } },
  },
  relationships: { base_token: { data: relation(mint) }, dex: { data: { id: 'orca' } } },
})

async function serve(t, fetchImpl, options) {
  const server = createApp({ fetchImpl, ...options }).listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => new Promise(resolve => server.close(resolve)))
  return async path => {
    const response = await fetch(`http://127.0.0.1:${server.address().port}${path}`)
    return { response, body: await response.json() }
  }
}

test('health, discovery, search, and cache freshness during an upstream outage', async t => {
  let now = 0
  let fail = false
  let requests = 0
  const get = await serve(t, url => {
    requests++
    if (fail) return failed()
    if (url.pathname.endsWith('/search/pools')) {
      assert.equal(url.searchParams.get('query'), 'rare & new')
      assert.equal(url.searchParams.get('network'), 'solana')
      return json({ data: [] })
    }
    assert.match(url.pathname, /\/(trending_pools|new_pools)$/)
    assert.equal(url.searchParams.get('include'), 'base_token,quote_token,dex')
    return json({
      data: [pool(BONK), { ...pool(BONK), id: 'eth_pool' }],
      included: [{ ...relation(BONK), attributes: { name: 'Bonk', symbol: 'BONK', image_url: 'https://example.com/bonk' } }],
    })
  }, { now: () => now })
  assert.deepEqual((await get('/health')).body, { ok: true, attribution: ATTRIBUTION, commit: null })
  const concurrent = await Promise.all([get(ROUTE + 'trending'), get(ROUTE + 'trending')])
  assert.equal(requests, 1)
  const [first, second] = concurrent
  assert.ok(concurrent.some(({ response }) => response.headers.get('X-Geckolens-Cache') === 'MISS'))
  assert.deepEqual(second.body, first.body)
  assert.deepEqual(first.body, [{
    poolAddress: POOL, mint: BONK, symbol: 'BONK', name: 'Bonk', imageUrl: 'https://example.com/bonk',
    priceUsd: 1.15, priceChange24h: 0.5, volume24h: 150, liquidityUsd: 100000, fdvUsd: null,
    buys24h: 3, sells24h: 5, poolCreatedAt: null, dexName: 'orca', attribution: ATTRIBUTION,
  }])
  assert.deepEqual((await get(ROUTE + 'new-pools')).body, first.body)
  assert.deepEqual((await get(ROUTE + 'search?q=rare%20%26%20new')).body, [])
  assert.equal((await get(ROUTE + 'search?q=%20')).response.status, 400)
  assert.equal((await get(ROUTE + 'search?q=a&q=b')).response.status, 400)
  now = 29_999
  assert.equal((await get(ROUTE + 'trending')).response.headers.get('X-Geckolens-Cache'), 'HIT')
  assert.equal(requests, 3)
  fail = true
  now = 30_000
  const stale = await get(ROUTE + 'trending')
  assert.equal(stale.response.headers.get('X-Geckolens-Cache'), 'STALE')
  assert.deepEqual(stale.body, first.body)
  now = 600_000
  assert.equal((await get(ROUTE + 'trending')).response.status, 503)
})

test('comparison profiles require an exact mint and never invent missing clues', async t => {
  const get = await serve(t, url => json({ data: { attributes: url.pathname.includes(USDC)
    ? { address: USDC, websites: ['invalid'] }
    : { address: SOL, websites: ['https://www.example.org/about'], holders: {
        count: 800, distribution_percentage: { top_10: '40.2' },
      } },
  } }))
  const profile = mint => get(ROUTE + 'mint-profile/' + mint)
  assert.deepEqual((await profile(SOL)).body,
    { mint: SOL, domain: 'example.org', holders: 800, top10Pct: 40.2, attribution: ATTRIBUTION })
  assert.deepEqual((await profile(USDC)).body,
    { mint: USDC, domain: null, holders: null, top10Pct: null, attribution: ATTRIBUTION })
  assert.equal((await profile(BONK)).response.status, 503)
  assert.equal((await profile('bad')).response.status, 400)
})

test('Demo uses CoinGecko headers for both APIs and falls back without credentials', async t => {
  const calls = []
  const get = await serve(t, (url, options) => {
    calls.push([url.hostname, url.pathname, options.headers, options.redirect])
    if (url.pathname.endsWith('/simple/price')) {
      const rates = Object.fromEntries(url.searchParams.get('vs_currencies').split(',').map(code => [code, 1]))
      return json({ solana: rates, 'usd-coin': rates })
    }
    return url.hostname === 'api.geckoterminal.com' ? json({ data: [] }) : failed()
  }, { demoApiKey: 'test-demo' })
  assert.equal((await get(ROUTE + 'fiat-rates')).body.solana.usd, 1)
  assert.deepEqual((await get(ROUTE + 'trending')).body, [])
  const headers = { 'x-cg-demo-api-key': 'test-demo' }
  assert.deepEqual(calls, [
    ['api.coingecko.com', '/api/v3/simple/price', headers, 'error'],
    ['api.coingecko.com', '/api/v3/onchain/networks/solana/trending_pools', headers, 'error'],
    ['api.geckoterminal.com', '/api/v2/networks/solana/trending_pools', undefined, undefined],
  ])
})

test('RWA and fiat prices use live feeds; Pro credentials are never passed to public fallback', async t => {
  let hasReference = true
  const get = await serve(t, (url, options) => {
    if (url.hostname === 'pro-api.coingecko.com') {
      assert.equal(options.headers['x-cg-pro-api-key'], 'test-key')
      if (url.pathname.includes('/tokens/')) assert.match(url.pathname, /^\/api\/v3\/onchain\//)
      return failed()
    }
    assert.equal(options.headers, undefined)
    if (url.hostname === 'api.geckoterminal.com') {
      assert.match(url.pathname, new RegExp('/tokens/multi/' + USDY))
      return json({ data: [token(USDY, { price_usd: '1.2', total_reserve_in_usd: '50000', image_url: 'https://assets.geckoterminal.com/usdy' }, [POOL])], included: [pool(USDY)] })
    }
    if (url.searchParams.get('ids') === 'solana,usd-coin') {
      const rates = Object.fromEntries(url.searchParams.get('vs_currencies').split(',').map(code => [code, 1]))
      return json({ solana: rates, 'usd-coin': rates })
    }
    return hasReference ? json({ 'ondo-us-dollar-yield': { usd: 1.1 } }) : failed()
  }, { apiKey: 'test-key', now: () => hasReference ? 0 : 31_000 })
  const { body: [asset] } = await get(ROUTE + 'rwa')
  assert.deepEqual({ ...asset, spreadPct: Math.round(asset.spreadPct * 100) / 100 }, {
    symbol: 'TKN', name: 'Token', mint: USDY, category: 'Treasury', priceUsd: 1.2,
    imageUrl: 'https://assets.geckoterminal.com/usdy',
    referencePriceUsd: 1.1, spreadPct: 9.09, priceChange24h: 0.5, liquidityUsd: 50000, attribution: ATTRIBUTION,
  })
  assert.deepEqual((await get(ROUTE + 'fiat-rates')).body.solana, { usd: 1, eur: 1, inr: 1, gbp: 1, jpy: 1 })
  hasReference = false
  const { body: [withoutReference] } = await get(ROUTE + 'rwa')
  assert.equal(withoutReference.referencePriceUsd, null)
  assert.equal(withoutReference.spreadPct, null)
  const getEmpty = await serve(t, url => json(url.pathname.includes('/tokens/') ? { data: [] } : {}))
  assert.deepEqual((await getEmpty(ROUTE + 'rwa')).body, [])
  assert.equal((await getEmpty(ROUTE + 'fiat-rates')).response.status, 503)
})

test('token audit uses pool evidence and distinguishes unknown authority from revoked authority', async t => {
  let now = 0
  const get = await serve(t, (url, options) => {
    if (options.body) {
      const { method, params } = JSON.parse(options.body)
      assert.equal(params[0], BONK)
      if (now > 0) return failed()
      if (method === 'getTokenLargestAccounts') return rpc(Array.from({ length: 11 }, (_, index) => ({ amount: '550', address: '1'.repeat(31) + String(index % 9 + 1) })))
      assert.equal(method, 'getAccountInfo')
      assert.deepEqual(params[1], { encoding: 'jsonParsed' })
      return rpc({ data: { parsed: { type: 'mint', info: { mintAuthority: null, freezeAuthority: null, supply: '10000' } } } })
    }
    if (url.pathname.endsWith('/ohlcv/hour')) {
      assert.equal(url.searchParams.get('limit'), '24')
      assert.equal(url.searchParams.get('token'), BONK)
      return json({ data: { attributes: { ohlcv_list: [[6, 13, 15, 12, 14, 60], [5, 11, 14, 10, 13, 50], [4, 12, 13, 10, 11, 40], [3, 11, 13, 10, 12, 30], [2, 10, 12, 9, 11, 20], [1, 10, 11, 9, 10, 10]] } } })
    }
    if (url.pathname.endsWith('/trades')) {
      return json({ data: [{ attributes: { tx_hash: 'tx', kind: 'buy', block_timestamp: 'date',
        volume_in_usd: '15', from_token_address: SOL, price_from_in_usd: '50', price_to_in_usd: '0.002' } }] })
    }
    if (url.pathname.endsWith('/' + USDC)) return json({}, 404)
    assert.match(url.pathname, new RegExp('/tokens/' + BONK))
    return json({ data: token(BONK, {}, now > 0 ? [] : [POOL]), included: [pool(BONK)] })
  }, { now: () => now })
  const { body } = await get(ROUTE + 'token/' + BONK)
  assert.equal(body.top10HolderPct, 55)
  assert.equal(body.authoritiesVerified, true)
  assert.equal(body.safetyScore, 74)
  assert.equal(body.riskLevel, 'CAUTION')
  assert.match(body.riskFactors[0], /at least half/)
  assert.deepEqual(body.ohlcv.map(candle => candle.timestamp), [1, 2, 3, 4, 5, 6])
  assert.equal(body.technical.bias, 'RISING')
  assert.equal(body.technical.support, 9)
  assert.equal(body.technical.resistance, 15)
  assert.equal(body.technical.candles, 6)
  assert.equal(body.topHolders.length, 10)
  assert.equal(body.topHolders[0].pct, 5.5)
  assert.equal(body.topHolders[0].address.length, 32)
  assert.equal(body.recentTrades[0].priceUsd, 0.002)
  assert.equal(body.topPools[0].buys24h, 3)
  assert.equal(body.topPools[0].sells24h, 5)
  now = 31_000
  const { body: partial } = await get(ROUTE + 'token/' + BONK)
  assert.equal(partial.mintAuthority, null)
  assert.equal(partial.authoritiesVerified, false)
  assert.equal(partial.top10HolderPct, null)
  assert.equal(partial.riskLevel, 'CAUTION')
  assert.deepEqual(partial.topPools, [])
  assert.deepEqual(partial.ohlcv, [])
  assert.equal((await get(ROUTE + 'token/' + USDC)).response.status, 404)
  assert.equal((await get(ROUTE + 'token/' + '1'.repeat(44))).response.status, 400)
})

test('same ticker never substitutes for a mint, even during a market outage', async t => {
  let listings = 0
  const get = await serve(t, (url, options) => {
    if (url.hostname === 'tokens.coingecko.com') {
      listings++
      return json({ tokens: [{ address: BONK, name: 'Bonk', symbol: 'BONK' },
        { address: SOL, name: 'Second listing', symbol: ' Bonk ' }] })
    }
    if (url.hostname === 'api.coingecko.com') return json({ [BONK]: { usd: 0.00002 } })
    if (url.hostname === 'api.dexscreener.com') return json([BONK, USDC].map(address => ({
      chainId: 'solana', baseToken: { address, name: 'Bonk', symbol: 'bonk' },
      pairAddress: POOL, liquidity: { usd: 200000 }, priceUsd: '0.00001',
    })))
    if (options.body) {
      if (JSON.parse(options.body).method === 'getTokenLargestAccounts') return rpc([{ amount: '1000' }])
      return rpc({ data: { parsed: { type: 'mint', info: { mintAuthority: null, freezeAuthority: null, supply: '10000' } } } })
    }
    return failed()
  })
  const { body: listed } = await get(ROUTE + 'token/' + BONK)
  assert.equal(listed.identity.status, 'LISTED')
  assert.deepEqual(listed.identity.matches.map(t => t.mint), [BONK, SOL])
  assert.equal(listed.priceUsd, 0.00002)
  const { body: other } = await get(ROUTE + 'token/' + USDC)
  assert.equal(other.identity.status, 'DIFFERENT_MINT')
  assert.deepEqual(other.identity.matches.map(t => t.mint), [BONK, SOL])
  assert.equal(other.riskLevel, 'CAUTION')
  assert.equal(other.mint, USDC)
  assert.equal(other.topPools[0].mint, USDC)
  assert.equal(other.priceUsd, 0.00001)
  assert.equal(listings, 1)
})

test('an incomplete secondary report cannot clear missing checks', async t => {
  const get = await serve(t, url => {
    if (url.hostname === 'api.rugcheck.xyz') return json({
      mint: BONK, token: { isInitialized: true, mintAuthority: null }, topHolders: [],
    })
    if (url.hostname === 'api.geckoterminal.com') return json({ data: token(BONK, { total_reserve_in_usd: 50000 }) })
    return failed()
  })
  const { body } = await get(ROUTE + 'token/' + BONK)
  assert.equal(body.authoritiesVerified, false)
  assert.equal(body.top10HolderPct, null)
  assert.equal(body.riskLevel, 'CAUTION')
  assert.equal(body.safetyScore, 60)
})

test('regulated tokens with deep liquidity are not treated like fragile small caps', async t => {
  let liquidity = '2000000000'
  let authority = POOL
  let now = 0
  const get = await serve(t, (url, options) => {
    if (url.hostname === 'tokens.coingecko.com') return json({ tokens: [{ address: BONK, symbol: 'TKN' }] })
    if (url.pathname.endsWith('/ohlcv/hour')) return json({ data: { attributes: { ohlcv_list: [] } } })
    if (url.pathname.endsWith('/trades')) return json({ data: [] })
    if (options.body) {
      if (JSON.parse(options.body).method === 'getTokenLargestAccounts') return rpc([{ amount: '1000' }])
      return rpc({ data: { parsed: { type: 'mint', info: { mintAuthority: authority, freezeAuthority: authority, supply: '100000' } } } })
    }
    return json({ data: token(BONK, {}, [POOL]), included: [{
      ...pool(BONK), attributes: { ...pool(BONK).attributes, reserve_in_usd: liquidity },
    }] })
  }, { now: () => now })
  const regulated = (await get(ROUTE + 'token/' + BONK)).body
  assert.equal(regulated.safetyScore, 100)
  assert.equal(regulated.riskLevel, 'SAFE')
  assert.deepEqual(regulated.riskFactors.slice(0, 2), [
    'Mint authority can issue additional tokens.', 'Freeze authority can freeze token accounts.'])
  now = 31_000
  liquidity = '5000'
  const fragile = (await get(ROUTE + 'token/' + BONK)).body
  assert.equal(fragile.riskLevel, 'HIGH_RISK')
  assert.equal(fragile.safetyScore, 40)
  authority = null
  for (liquidity of [null, '0', '9999']) {
    now += 31_000
    const { body } = await get(ROUTE + 'token/' + BONK)
    assert.equal(body.riskLevel, 'CAUTION')
    assert.equal(body.liquidityUsd, liquidity === null ? null : Number(liquidity))
  }
})

test('Jupiter quotes and non-executable spot estimates both use token base units', async t => {
  let now = 0
  const get = await serve(t, url => {
    if (url.hostname === 'lite-api.jup.ag') {
      assert.equal(url.searchParams.get('amount'), '10000000')
      return now === 0 ? json({ outAmount: '501000', routePlan: [{}] }) : failed()
    }
    assert.match(url.pathname, new RegExp('/tokens/multi/' + SOL + ',' + USDC))
    return json({ data: [
      token(SOL, { price_usd: '50', decimals: 9 }),
      ...(now === 31_000 ? [token(USDC, { price_usd: '1', decimals: 6 })] : []),
    ] })
  }, { now: () => now })
  const { body: jupiter } = await get(ROUTE + 'quote?' + quoteQuery)
  assert.equal(jupiter.isEstimate, false)
  assert.equal(jupiter.source, 'Jupiter')
  now = 31_000
  const { body: estimate } = await get(ROUTE + 'quote?' + quoteQuery)
  assert.deepEqual(estimate, {
    inAmount: '10000000', outAmount: '500000', inputMint: SOL, outputMint: USDC,
    source: 'CoinGecko', isEstimate: true, attribution: ATTRIBUTION,
  })
  now = 62_000
  assert.equal((await get(ROUTE + 'quote?' + quoteQuery)).response.status, 503)
  assert.equal((await get(ROUTE + 'quote?' + quoteQuery.replace('10000000', '18446744073709551616'))).response.status, 400)
})

test('Seeker tier checks the on-chain mint group, not zero balances or SKR alone', async t => {
  let now = 0
  const account = (mint, amount, decimals) => ({ account: { data: { parsed: { info: { mint, tokenAmount: { amount, decimals } } } } } })
  const get = await serve(t, (_url, options) => {
    const { method, params } = JSON.parse(options.body)
    if (now >= 93_000) return failed()
    if (method === 'getBalance') return rpc(1_500_000_000)
    if (method === 'getTokenAccountsByOwner') {
      return rpc(params[1].programId ? [account(SGT, now < 62_000 ? '1' : '0', 0)]
        : [account('SKR', '1250000', 6), account('SKR', '250000', 6)])
    }
    assert.equal(method, 'getMultipleAccounts')
    assert.deepEqual(params[0], [SGT])
    return rpc([{ owner: TOKEN_2022, data: { parsed: { type: 'mint', info: { extensions: [
      { extension: 'tokenGroupMember', state: { mint: SGT, group: now === 0 ? GROUP : 'other' } },
      { extension: 'metadataPointer', state: { metadataAddress: GROUP } },
    ] } } } }])
  }, { now: () => now })
  const path = ROUTE + 'wallet/' + SOL + '/seeker'
  const standard = { solBalance: 1.5, skrBalance: 1.5, hasSkrToken: true, hasSeekerGenesisToken: false, seekerTier: 'Standard' }
  assert.deepEqual((await get(path)).body, { ...standard, hasSeekerGenesisToken: true, seekerTier: 'Seeker Verified' })
  now = 31_000
  assert.deepEqual((await get(path)).body, standard)
  now = 62_000
  assert.deepEqual((await get(path)).body, standard)
  now = 93_000
  assert.equal((await get(path)).response.status, 503)
})
