# GeckoLens

**Point your Seeker at any Solana token QR or contract — instant CoinGecko rug-check, live DEX depth, tactile risk haptics, gamified Hunter XP, home-screen widget & one-tap MWA signing.**

[Download APK](https://github.com/Shijas786/geckolens/releases/download/v1.0.0/geckolens-v1.0.0.apk) · [Demo Video](https://github.com/Shijas786/geckolens/releases/download/v1.0.0/geckolens-demo.mp4) · [Demo video in this repo](docs/geckolens-demo.mp4)

GeckoLens helps you discover long-tail Solana tokens and see what you can verify before acting. Compare liquidity, pool age, trade activity, and token permissions; audit a contract from a QR code; then pin the token or set a price alert. The Safety Score is a heuristic, not a guarantee of safety. Alerts are evaluated while the app is open.

## Verify it in 2 minutes

With Node.js and an Android API 34+ emulator already set up:

| Step | What to do | What to expect |
| --- | --- | --- |
| Install APK | Download the [APK](https://github.com/Shijas786/geckolens/releases/download/v1.0.0/geckolens-v1.0.0.apk) and run `adb install -r geckolens-v1.0.0.apk`. | A debug-signed demo build of GeckoLens appears in the launcher. |
| Run Proxy | From the checkout, run `cd server && npm ci && npm start`, then open GeckoLens. | Radar loads live trending Solana pools via `http://10.0.2.2:8787`. |
| Scan/Audit | Open **Lens → BONK**, paste a Solana mint, or scan a token QR after granting camera access. | See the risk gauge, chart, DEX activity, Jupiter quote, and **+25 XP** on a completed audit. |
| Connect & Sign via Fake Wallet | Run `npx --yes solana-mobile@latest device install --device emulator-5554 fakewallet` (adjust the device ID as needed). In **Wallet**, tap **Connect with Seeker**, authorize in Fake Wallet, then tap **Sign Verification Message** and authorize signing. | GeckoLens shows the wallet address and Base58 signature. Fake Wallet can report that the dApp identity is unverified; the emulator test used manual authorization. No transaction is submitted. |
| Pin Widget | Open an audit, tap **Pin to Home Widget**, and confirm in the launcher. | The widget shows the token, price, 24h change, Safety Score, and CoinGecko attribution. |

## Screenshots

| Radar | Token Audit | RWA | Wallet & Alerts | Home-screen widget |
| --- | --- | --- | --- | --- |
| ![Live Radar and Hunter Rank](docs/screenshots/01-radar.png) | ![Safety Score gauge, price chart, and Jupiter quote](docs/screenshots/02-audit.png) | ![Tokenized asset prices, spreads, and liquidity](docs/screenshots/03-rwa.png) | ![Fake Wallet address and Base58 signature](docs/screenshots/04-wallet-mwa.png) | ![Pinned token price, change, and Safety Score](docs/screenshots/05-widget.png) |

## How CoinGecko API is used

The Android app calls the Express proxy in [`server/`](server/). **Zero API keys are stored in the APK.** The server uses CoinGecko Pro Onchain when configured and public GeckoTerminal for on-chain market data otherwise. Copy [`server/.env.example`](server/.env.example) to `server/.env` to set `PORT`, the optional server-side `COINGECKO_API_KEY`, and `SOLANA_RPC_URL`. Never commit `server/.env`.

| Proxy endpoint | What it provides |
| --- | --- |
| `GET /health` | Proxy health and CoinGecko attribution. |
| `GET /api/solana/trending` | Trending Solana pools, with price, liquidity, volume, and buy/sell activity. |
| `GET /api/solana/new-pools` | Newly launched Solana pools in the same normalized format. |
| `GET /api/solana/search?q=...` | Solana pool search by token or contract. |
| `GET /api/solana/rwa` | On-chain markets and CoinGecko reference prices for assets such as USDY, XAUt0, and SPYx. |
| `GET /api/solana/token/:mint` | Token metadata, top pools, hourly candles, and recent trades, combined with Solana RPC authority and holder checks for the Safety Score. Missing checks are shown as unverified. |
| `GET /api/solana/quote?inputMint=...&outputMint=...&amount=...` | Jupiter quote; if unavailable, a CoinGecko spot estimate is clearly labeled and cannot be used to sign a quote proof. Amount is in input-token base units. |
| `GET /api/solana/fiat-rates` | CoinGecko SOL and USDC rates in USD, EUR, INR, GBP, and JPY. |
| `GET /api/solana/wallet/:address/seeker` | SOL balance, SGT ownership, and SKR holdings via Solana mainnet RPC. |

The proxy coalesces duplicate in-flight requests and caches successful responses in memory for 30 seconds. Eligible market reads can serve last-known data on upstream failure; expired quotes and wallet verification results are never served. `X-Geckolens-Cache` reports `HIT`, `MISS`, or `STALE`. **Powered by CoinGecko API** appears in Radar, the Token Audit footer, RWA, and the widget (compact widget label: **Powered by CoinGecko**).

## How Solana Mobile is used

- **Native app:** Built in Kotlin and Jetpack Compose using the official Solana Mobile [`kotlin-compose-minimal`](https://github.com/solana-mobile/templates/tree/main/mobile/kotlin-compose-minimal) template.
- **Seeker Connect / Mobile Wallet Adapter:** Connect, authorize, and sign an off-chain verification message or Jupiter quote proof. The emulator flow was verified with the official Solana Mobile Fake Wallet. Signing a quote proof does not execute a swap.
- **SGT and SKR:** The proxy verifies Token-2022 Seeker Genesis Token group membership and reads SKR holdings on-chain. Fake Wallet can demonstrate connect and sign without holding either token.
- **Solana Pay:** Generate a payment QR with a recipient and SOL amount calculated from a CoinGecko fiat rate. Creating a QR does not send funds.
- **Solana dApp Store:** [`publishing/config.yaml`](publishing/config.yaml) contains publishing metadata. Store submission still requires a signed production build and a reachable HTTPS proxy.

## Setup & Run

### Proxy server

Requires Node.js 22+.

```sh
cd server
npm ci
cp .env.example .env
npm start
```

In another terminal, verify it with `curl http://localhost:8787/health`. For proxy checks, run `npm run check && npm test` from `server/`.

### Android app

Requires JDK 21, Android SDK Platform 37, Build Tools 37.0.0, and an emulator or Android device (min SDK 26). Set `JAVA_HOME` and `ANDROID_HOME`, then run from the repository root:

```sh
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.geckolens/.MainActivity
```

The prebuilt APK targets the Android emulator's host alias, `http://10.0.2.2:8787`. For a physical Seeker, rebuild against a trusted HTTPS proxy with `./gradlew assembleDebug -PproxyBaseUrl=https://your-proxy.example`. For a local USB test, use `adb reverse tcp:8787 tcp:8787` and rebuild with `-PproxyBaseUrl=http://localhost:8787`. Allow notifications to see **Wallet → Test Alert Now**.
