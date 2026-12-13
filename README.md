# GeckoLens

**Two Solana tokens call themselves Bonk. Which address did you mean to buy?**

[Install Android APK](https://github.com/Shijas786/geckolens/releases/download/v1.2.1/geckolens-v1.2.1.apk) · [Try both QR codes](https://geckolens-production.up.railway.app/) · [Watch the demo](https://youtu.be/77TxSQGkfwY) · [Privacy](https://geckolens-production.up.railway.app/privacy.html)

GeckoLens checks a mint against [CoinGecko’s Solana token list](https://tokens.coingecko.com/solana/all.json) before you connect a wallet. Share a mint from chat, scan a QR code or pick a screenshot. When a ticker matches but the address doesn't, open the listed mint directly from the warning and compare liquidity, pool age, trading activity and token permissions. A listing isn't an endorsement, and the Safety Score is a heuristic, not a guarantee of safety.

## Verify it in 2 minutes

Use an Android device or emulator with internet access. No local server or API key is needed. Radar, token audits and real assets show logos from market feeds when available, otherwise initials. Logos can be copied; always compare mints.

| Step | What to do | What to expect |
| --- | --- | --- |
| Install | Open the signed APK or run `adb install -r geckolens-v1.2.1.apk`. If upgrading from the debug-signed 1.0 demo, uninstall it first (clears local data). | Radar shows Solana pools via the [hosted proxy](https://geckolens-production.up.railway.app/health). |
| Compare | Tap **The Bonk challenge** on Radar before adding watchlist pins, or scan **01 / BONK** from the [field test](https://geckolens-production.up.railway.app/) in Lens. | Look for **Same ticker, different mint** on `BonkUg…hwWY`. Tap **Compare with listed BONK** to check `DezXAZ…B263` side by side. Send both addresses back to chat via the share sheet. The list and market data can change. |
| Connect & Sign via Fake Wallet | Run `npx --yes solana-mobile@latest device install --device emulator-5554 fakewallet` (adjust the device ID as needed). In **Wallet**, tap **Connect with Seeker**, authorize in Fake Wallet, then tap **Sign Verification Message** and authorize signing. | GeckoLens shows the wallet address and Base58 signature. Fake Wallet can report that the dApp identity is unverified; the emulator test used manual authorization. No transaction is submitted. |
| Keep watch | In an audit, tap **Pin widget** and confirm in the launcher, or choose **Set alert** and allow notifications. | Tap the widget to reopen the audit. Price and liquidity alerts run in the foreground and on a best-effort 15-minute Android job schedule. Battery limits and network availability can delay delivery. |

## Send a signed mint receipt

When someone in a group chat asks “which Bonk?”, open the intended audit and choose **Mint receipt → Review & sign receipt**. Check the full mint and wallet in the message before approving in your wallet. **Verify** opens a browser, or **Share** sends the link to someone else. No recipient wallet or APK required.

The link contains a Base64URL-encoded UTF-8 message and Ed25519 signature after `#`. The browser checks the signed bytes against the public wallet in the message using locally served @noble/ed25519 and Web Crypto for SHA-512. The fragment isn't sent to the HTTP server, but anyone with the link can read it. This proves who signed the address, not the signer's identity, the timestamp, market data, token safety or a transaction.

## From a ticker to a position

- **Wallet → Sweep my wallet** reads SPL and Token-2022 accounts, adds balances by mint using integer base units, and checks up to 30 positive-balance mints with nonzero decimals against CoinGecko. Ticker conflicts come first. Unknown metadata is not a match. This is not a complete portfolio valuation.
- **Exit test** asks Jupiter what a selected amount would return in USDC. Enter a hypothetical amount on an audit, or choose 10%, 50% or 100% of the balance from your last sweep. Any fallback spot estimate is labeled, not a route. No order is placed; a quote cannot guarantee a sale or account transferability.
- **Set alert → Mint Watch** saves verified mint and freeze authorities and/or a top-pool liquidity baseline locally. On fresh checks it flags a permission change or a 20% drop on the same pool and feed. Pip then requests a roughly $10 exit quote where possible and sends a single notification. Re-arm to reset the baseline. Checks are periodic, not real-time. A new top pool isn't compared against a different pool.

## Home screen

- **Pip** shows one mint’s price, 24h move and score. The bell opens the alert editor. Pip and Tide cycle through poses on supported launchers.
- **Tide** is a compact price tile for a second mint. Copies of a design follow the same selection.
- **Watchlist** keeps the three most recently pinned mints on Radar and on your launcher. Different mints with the same ticker get separate rows. Tap a row to audit it, **Scan** to open Lens, or the refresh arrow to request fresh prices. Remove rows from Radar. Android schedules background widget updates about every 30 minutes, not in real time.

Tap Pip on Radar to preview colors, equip an unlocked variant or follow your rank automatically. Tap the mascot in the collection to cycle through a wave, a wink and thumbs-up, a bubble, a dance and a gasp. Android 9+ plays pre-rendered poses; Android 8 uses blink frames. The short voice reactions are bundled offline; disable them under **Wallet → Pip’s voice**.

## Screenshots

| Radar | Mint comparison | Signed receipt | Home screen |
| --- | --- | --- | --- |
| ![Radar and Bonk challenge](docs/screenshots/01-radar.png) | ![Two Bonk mints with different freeze permissions](docs/screenshots/02-audit.png) | ![Signed mint receipt with Verify and Share actions](docs/screenshots/04-wallet-mwa.png) | ![Pip and Tide widgets](docs/screenshots/05-widget.png) |

## How CoinGecko API is used

The Android app calls the Express proxy in [`server/`](server/). **Zero API keys are stored in the APK.** For local development, copy [`server/.env.example`](server/.env.example) to `server/.env` to set `PORT` and `SOLANA_RPC_URL`. Never commit `server/.env`.

To authenticate price and on-chain requests, set `COINGECKO_DEMO_API_KEY` for Demo or `COINGECKO_API_KEY` for Analyst/Pro on the server. Pro takes precedence if both are set. Without a key, or if the authenticated request fails, the proxy uses public CoinGecko and GeckoTerminal endpoints without credentials.

| Proxy endpoint | What it provides |
| --- | --- |
| `GET /health` | Proxy health and CoinGecko attribution. |
| `GET /api/solana/trending` | Trending Solana pools, with price, liquidity, volume, and buy/sell activity. |
| `GET /api/solana/new-pools` | Newly launched Solana pools in the same normalized format. |
| `GET /api/solana/search?q=...` | Solana pool search by token or contract. |
| `GET /api/solana/rwa` | On-chain markets and CoinGecko reference prices for assets such as USDY, XAUt0, and SPYx. |
| `GET /api/solana/token/:mint` | CoinGecko mint identity, same-symbol matches, token metadata, top pools, hourly candles and recent trades, combined with Solana authority and holder checks. Missing checks are shown as unverified. |
| `GET /api/solana/quote?inputMint=...&outputMint=...&amount=...` | Jupiter quote; if unavailable, a CoinGecko spot estimate is clearly labeled and cannot be used to sign a quote proof. Amount is in input-token base units. |
| `GET /api/solana/fiat-rates` | CoinGecko SOL and USDC rates in USD, EUR, INR, GBP, and JPY. |
| `GET /api/solana/wallet/:address/seeker` | SOL balance, SGT ownership, and SKR holdings via Solana mainnet RPC. |

The proxy coalesces duplicate in-flight requests and caches successful responses in memory for 30 seconds. Eligible market reads can serve last-known data on upstream failure; expired quotes and wallet verification results are never served. `X-Geckolens-Cache` reports `HIT`, `MISS`, or `STALE`. **Powered by CoinGecko API** appears alongside the data, including Solana Pay conversions and all three widgets. Widget refreshes run as Android jobs with the same 22-second read timeout as in-app audits. “Last known” marks saved values after an unsuccessful refresh. DEX Screener fallback data is labeled separately.

## How Solana Mobile is used

- **Native app:** Built in Kotlin and Jetpack Compose using the official Solana Mobile [`kotlin-compose-minimal`](https://github.com/solana-mobile/templates/tree/main/mobile/kotlin-compose-minimal) template.
- **Seeker Connect / Mobile Wallet Adapter:** Connect, authorize, and sign an off-chain verification message or Jupiter quote proof. The emulator flow was verified with the official Solana Mobile Fake Wallet. Signing a quote proof does not execute a swap.
- **SGT and SKR:** The proxy verifies Token-2022 Seeker Genesis Token group membership and reads SKR holdings on-chain. Fake Wallet can demonstrate connect and sign without holding either token.
- **Solana Pay:** Generate a payment QR with a recipient and SOL amount calculated from a CoinGecko fiat rate. Creating a QR does not send funds.
- **Solana dApp Store:** [`publishing/config.yaml`](publishing/config.yaml) contains draft publishing metadata. The signed release and [Android association](https://geckolens-production.up.railway.app/.well-known/assetlinks.json) use the same signing certificate. Not yet listed in the store.

## Setup & Run

### Proxy server

Requires Node.js 22+.

```sh
cd server
npm ci
cp .env.example .env
npm start
```

In another terminal, verify it with `curl http://localhost:8787/health`. For proxy checks, run `npm run check && npm test` from `server/`. When the data proxy uses HTTP, shared receipts still use the hosted HTTPS verifier because Web Crypto requires a secure context.

### Android app

Requires JDK 21, Android SDK Platform 37, Build Tools 37.0.0, and an emulator or Android device (min SDK 26). Set `JAVA_HOME` and `ANDROID_HOME`, then run from the repository root:

```sh
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.geckolens/.MainActivity
```

The default is `https://geckolens-production.up.railway.app`. For a local emulator proxy, rebuild with `./gradlew assembleDebug -PproxyBaseUrl=http://10.0.2.2:8787`. For a local USB test, use `adb reverse tcp:8787 tcp:8787` and rebuild with `-PproxyBaseUrl=http://localhost:8787`. Allow notifications to see **Wallet → Test Alert Now**.

The server can fall back to DEX Screener, Jupiter and RugCheck when upstream data is limited. Some audits may lack charts, trades or holder data. Android labels delayed market data; a delayed or unavailable registry result should be rechecked before acting. The app does not submit swaps or request private keys.
