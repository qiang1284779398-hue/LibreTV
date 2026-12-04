# Antigravity Android Portability Audit

This isolated tool folder audits the official Google Antigravity desktop installer before an Android port is attempted. It does not modify LibreTV application code.

## Run it

1. Open the repository's Actions tab.
2. Select Antigravity installer audit.
3. Tap Run workflow.
4. Download the antigravity-audit-report artifact when the run finishes.

The workflow resolves the first Windows x64 Antigravity App installer link from Google's official download page at run time. It records the source URL, SHA-256, Authenticode signature, PE metadata, archive listing (when 7-Zip is available), and Electron/Chromium/ASAR/native-module indicators.

## Limits

- The installer binary is not published as an artifact; only reports are uploaded.
- The installer is not executed. No credentials, cookies, signing keys, or user data are extracted.
- Static markers are clues, not proof of bundled components.
- This audit is not an Android port. It identifies what must be independently reimplemented.

Official source: https://antigravity.google/download
