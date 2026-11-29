# Sparrowcrypt — EVM Wallet Balance Scanner

Android application for on-device wallet creation and live balance checks through public EVM JSON-RPC endpoints.

## Implemented

- Create a BIP-39 wallet with an encrypted Web3 keystore stored in the app's private files directory.
- Display the recovery phrase once immediately after wallet creation. The phrase is not sent to any server.
- Query native balances on Ethereum, Base, Polygon, and BNB Chain through public RPC endpoints.
- Query balances for a curated ERC-20 registry (USDC/WETH/WPOL/USDT/WBNB) on supported networks.
- Show positive balances and sort results by token amount or scan timestamp.
- Black/purple theme and Scan/Results/Wallet/Settings navigation.

## Important scope limitations

This is a working balance scanner for the configured networks and token registry, **not** a global indexer of every token or contract on every blockchain. Unknown ERC-20 contracts are not discovered automatically. Native/token balances do not prove that an asset is claimable or abandoned.

The Claim/Recovery Engine, eligibility verification for arbitrary contracts, transaction simulation/signing, exchange deposit checks, encrypted backup/export, and automatic claim discovery are not implemented yet. No claim or transfer transaction is sent by this version.

## Wallet security

- The keystore is saved inside the app's private internal storage.
- The wallet password is used to encrypt the keystore and is not stored by the app.
- The recovery phrase is shown once during creation. Store it offline; anyone with it can control the wallet.
- Uninstalling the app or clearing its data can delete the local keystore. A safe backup/export feature is still required before storing valuable assets.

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
