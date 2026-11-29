# Sparrowcrypt — EVM Wallet Scanner & Recovery Tools

Android EVM wallet scanner with local wallet custody, token discovery, contract call inspection, transaction simulation/signing, and explicit user-approved recovery workflows.

## Implemented

- Create a BIP-39 wallet with an encrypted Web3 keystore stored in app-private storage.
- Import a BIP-39 recovery phrase locally. The phrase is validated for word count and checksum; a new password-encrypted keystore is created.
- Import an encrypted Web3 keystore JSON after validating its password and deriving the wallet address.
- Export the active password-encrypted keystore using Android's document picker.
- Read native balances on Ethereum, Base, Polygon, and BNB Chain.
- Read curated ERC-20 balances, discover ERC-20 contracts from wallet Transfer events, and manually add a token contract by address.
- Token discovery scans a user-configurable rolling range (1,000–2,000,000 blocks) per supported chain in 2,000-block chunks, up to 300 discovered contracts per chain. Zero-balance discovered contracts can be shown as historical candidates. This is not a complete wallet transaction history; provider log limits and RPC availability can reduce coverage.
- Automatic RPC failover across multiple public endpoints per chain, one retry per endpoint, and an on-demand RPC health/latency check.
- Read-only `eth_call` against a user-supplied contract and calldata.
- Transaction preflight with `eth_call`, `eth_estimateGas`, gas-price and native-balance checks.
- Locally sign and broadcast the user-prepared transaction only after explicit approval; show transaction hash and poll for a receipt status.
- Calldata templates for common `claim()`, `claim(uint256)`, `claim(address)`, `claim(address,uint256)`, `redeem(uint256)`, and a Uniswap-style Merkle distributor claim tuple.
- Heuristic detection of common claim selectors in deployed bytecode (not ABI proof), plus local Merkle proof verification for the Uniswap MerkleDistributor packed-leaf format.
- Local recent transaction outcome history (up to 30 entries), including confirmed, reverted, pending, and signing/broadcast failures.
- Simulation displays raw `eth_call` return data; a reliable token amount requires the correct contract ABI and return-value decoding.
- Black/purple theme and Scan/Results/Wallet/Settings navigation.

## Important claim / eligibility limits

Templates only encode function calldata. They do not prove that the target contract implements that function, that the connected wallet is eligible, or that a claim is authorized. The user must verify the exact contract ABI and official claim rules. Merkle proofs must come from the project's trusted official source; the app never guesses or fabricates proofs. A successful `eth_call` is not proof of ownership, eligibility, or a right to recover assets.

No arbitrary-contract ABI registry, verified-source parser, provider-backed full historical indexer (Alchemy/Covalent/Moralis/Bitquery), automated project allowlist eligibility lookup, or universal automatic claim discovery is included yet. Bytecode selector matching is heuristic only. The biometric unlock option is also not included in this build. Claim submission remains a user-prepared transaction with explicit signing consent. The app does not access other people's wallets or exploit token approvals.

## Token discovery and RPC limits

Discovery searches ERC-20 `Transfer` events involving the active wallet in a user-selected rolling block range (1,000–2,000,000) on supported chains. It processes 2,000-block chunks and caps metadata inspection at 300 contracts per chain. Tokens with no recent transfers, non-standard event behavior, tokens on unsupported networks, or events outside the scan window may be missed. Manual contract entry is available. RPC errors are surfaced as warnings; they must not be interpreted as zero balances. Public RPCs can rate-limit requests or return incomplete data.

## Wallet security

- Seed phrase import and keystore import happen locally on the device.
- Seed phrases and wallet passwords are not sent to RPC endpoints or stored in app preferences.
- Exported keystores remain password-encrypted. Store the keystore file and its password separately.
- A recovery phrase grants full control of the wallet; store it offline and never share it.
- Android app-data backup is disabled. Export an encrypted keystore before uninstalling or clearing app data.
- Import replaces the active wallet reference. Keep a backup of the previously active wallet before importing another wallet.

## Build

Open in Android Studio (AGP 8.7.3, Gradle 8.9, JDK 17) or run:

```bash
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## Supported networks

| Network | Chain ID | Native asset |
|---|---:|---|
| Ethereum | 1 | ETH |
| Base | 8453 | ETH |
| Polygon | 137 | POL |
| BNB Chain | 56 | BNB |
