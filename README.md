# Sparrowcrypt — EVM Wallet Scanner & Recovery Tools

Android application for local wallet custody, EVM balance discovery, read-only contract checks, transaction simulation, and explicit user-approved transaction signing.

## Implemented

- Create a BIP-39 wallet with an encrypted Web3 keystore in the app's private files directory.
- Display the recovery phrase once after wallet creation.
- Read native balances on Ethereum, Base, Polygon, and BNB Chain.
- Read curated ERC-20 balances and discover additional ERC-20 contracts from wallet Transfer logs.
- Token discovery scans a rolling 5,000-block range per supported chain and limits metadata inspection to 150 contracts per chain. It is not a complete historical/global indexer.
- Run read-only `eth_call` against a user-supplied arbitrary contract address and calldata.
- Simulate a user-prepared transaction with `eth_call` and `eth_estimateGas`, estimate gas cost, locally sign with the Recovery Wallet, and broadcast only after the user presses the explicit approval button.
- Export the password-encrypted Web3 keystore through Android's document picker.
- Black/purple theme and Scan/Results/Wallet/Settings navigation.

## Recovery and eligibility limits

A successful `eth_call` only shows that the supplied read-only call returned data. It does **not** prove wallet eligibility, ownership, or a right to claim. The user must supply the contract address and ABI-encoded calldata; the app does not yet fetch verified ABIs, decode arbitrary function signatures, discover claim functions automatically, or verify every project's Merkle/allowlist rules. There is no automatic claim execution.

Transaction simulation is a preflight, not a guarantee of success: state, nonce, gas price, and contract behavior can change before broadcast. Always verify chain, destination, value, calldata, and fee. Signing is local; broadcasting sends the signed transaction to the selected public RPC. The app does not access other people's wallets or exploit token approvals.

## Token discovery limits

Discovery uses ERC-20 `Transfer` events involving the wallet in the most recent 5,000 blocks on supported chains. Tokens with no recent transfers, non-standard event behavior, tokens on other networks, and tokens beyond provider log limits can be missed. RPC errors are shown as discovery limitations and must not be interpreted as zero balance.

## Wallet security

- The keystore remains encrypted with the wallet password when exported.
- The wallet password is not stored by the app.
- Store the exported JSON keystore and its password separately.
- The recovery phrase grants full control of the wallet; store it offline and never share it.
- Android backup is disabled for app data. Keep an independent encrypted keystore export before uninstalling or clearing app data.

## Build

Open in Android Studio (AGP 8.7.3, Gradle 8.9, JDK 17) or run:

```bash
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## Supported RPC networks

| Network | Chain ID | Native asset |
|---|---:|---|
| Ethereum | 1 | ETH |
| Base | 8453 | ETH |
| Polygon | 137 | POL |
| BNB Chain | 56 | BNB |

Public RPC providers may rate-limit or become unavailable. Do not treat a failed RPC request as a zero balance.
