# Sparrowcrypt — Token Recovery Scanner

Android application for discovering legitimately claimable public token distributions and recoverable assets, with a self-custody recovery wallet.

## Current status

This repository is the Android foundation and UI prototype. It does **not** yet scan mainnet contracts, claim tokens, or create a funded wallet. The interface must never present demo data as real discoveries.

## Safety model

- Only permissionless distributions or assets for which the app wallet has a verifiable claim right may be claimed.
- Never sweep tokens from unrelated wallets or exploit token approvals.
- Every transaction must be simulated, explained, and explicitly approved by the user.
- Private keys and recovery phrases must remain on-device; never send them to a backend.
- Show gas estimates, token contract, network, recipient, and risks before signing.
- Treat token price/liquidity as unverified until independently checked.

## Modules

1. Global Blockchain Scanner
2. Eligibility & Recovery Checker
3. Claim / Recovery Engine
4. Recovery Wallet
5. Exchange Readiness Checker

## Build

Open the project in Android Studio (AGP 8.7.3, Gradle 8.9, JDK 17) or run:

```bash
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## Roadmap

- [x] Android Compose project and simple black/purple UI
- [x] Scan/results/wallet/settings navigation
- [ ] Secure local wallet creation and encrypted backup
- [ ] EVM chain RPC adapters and contract registry
- [ ] Public distribution discovery and eligibility verification
- [ ] Transaction simulation and user-approved claims
- [ ] Token authenticity, liquidity and exchange compatibility checks
