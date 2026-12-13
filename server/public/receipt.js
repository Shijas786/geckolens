const alphabet = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz'

function address(value) {
  let number = 0n
  for (const char of value) {
    const digit = alphabet.indexOf(char)
    if (digit < 0) throw new Error('Invalid address')
    number = 58n * number + BigInt(digit)
  }
  const bytes = []
  while (number) {
    bytes.push(Number(number & 255n))
    number >>= 8n
  }
  for (const _ of value.match(/^1*/)[0]) bytes.push(0)
  if (bytes.length !== 32) throw new Error('Invalid address length')
  return Uint8Array.from(bytes.reverse())
}

function decode(value) {
  return Uint8Array.from(atob(value.replaceAll('-', '+').replaceAll('_', '/')), c => c.charCodeAt(0))
}

export async function verifyReceipt(fragment) {
  if (!/^[\w-]{1,512}\.[\w-]{86}$/.test(fragment)) throw new Error('Invalid receipt')
  const [payload, signature] = fragment.split('.').map(decode)
  const message = new TextDecoder('utf-8', {fatal: true, ignoreBOM: true}).decode(payload)
  const match = /^GeckoLens mint receipt v1\nChain: solana:mainnet\nWallet: (\w{32,44})\nMint: (\w{32,44})\nTime: (\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z)\nI checked this address\. Not an endorsement or transaction authorization\.$/.exec(message)
  if (!match || !Number.isFinite(Date.parse(match[3]))) throw new Error('Unexpected message')
  const [, wallet, mint, time] = match
  address(mint)
  const key = await crypto.subtle.importKey('raw', address(wallet), 'Ed25519', false, ['verify'])
  if (!await crypto.subtle.verify('Ed25519', key, signature, payload)) throw new Error('Invalid signature')
  return {wallet, mint, time, message}
}
