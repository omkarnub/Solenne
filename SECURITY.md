# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in Solenne (Android app, Windows PC companion, Face Studio, or shared face library), **please do not open a public issue**.

Instead, report it privately via GitHub Security Advisories on this repository (`https://github.com/omkarnub/Solenne/security/advisories/new`).

Please include:
- Affected component(s) and version/commit
- Steps to reproduce or proof of concept
- Potential impact

We aim to acknowledge reports within 72 hours and provide a fix or mitigation plan before coordinated public disclosure.

## Supported Versions

Solenne is currently in pre-release development. Only the latest commit on the default branch receives security fixes.

## Security Architecture Summary

- **Transport:** TLS WebSocket (`wss://`) on port `9443` with SHA-256 certificate fingerprint pinning on Android.
- **Pairing (v2):**
  - QR code pairing embeds the full 64-hex SHA-256 certificate fingerprint and a single-use 128-bit secret (`solenne://pair?v=2&host=...&port=9443&fp=...&secret=...`).
  - Manual 6-digit pairing computes a TLS-certificate-and-nonce-bound Short Authentication String (SAS) and requires explicit approval on the PC.
- **Credentials:**
  - Android stores bearer tokens in DataStore encrypted with an Android Keystore AES-256-GCM key.
  - PC wraps its TLS private key with Windows DPAPI, restricts data-directory file ACLs to the current user, and persists only SHA-256 hashes of device tokens (with 90-day expiry and rotation).
- **Remote Execution Controls:**
  - The phone cannot supply or modify shell commands, URLs, or `confirmed` flags.
  - Destructive/power actions and custom commands require explicit PC-side approval (and `deck_allow_remote_commands` defaults to `false`).
- **Updates:**
  - The PC updater fails closed unless `SHA256SUMS.txt` and its detached Ed25519 signature (`SHA256SUMS.txt.sig`) verify against the embedded `SOLENNE_UPDATE_PUBKEY_HEX` public key, and refuses version downgrades or non-HTTPS/non-GitHub redirects.
