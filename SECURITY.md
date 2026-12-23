# Security Policy

## Supported versions

This project is in early development. Security fixes are intended for the current `main` branch; older development builds are not guaranteed to receive updates.

## Reporting a vulnerability

Prefer [GitHub's private vulnerability reporting page](https://github.com/GouravBi03/Echo/security/advisories/new) if private reporting is enabled. Otherwise contact the maintainer privately through their [GitHub profile](https://github.com/GouravBi03). If you cannot find a private channel, open an issue requesting a private contact method **without describing the vulnerability or posting secrets**.

Include the affected version or commit, reproduction steps, expected and actual behavior, and the potential impact. Share only what is necessary; redact credentials and personal data. Please allow time for investigation and coordinated disclosure.

## Safe development and distribution

- Never commit `.env`, signing keystores, API keys, credentials, or sensitive logs.
- The game is designed to run offline. Review any proposed new permission or network dependency.
- Treat debug APKs as development artifacts, not production releases.
- Verify build provenance and dependencies before distributing binaries.
