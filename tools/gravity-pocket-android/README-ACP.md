# Gravity Pocket — Antigravity ACP Android client

This Android app is an ACP client for the official Antigravity CLI. The agent runs on the same Android phone inside Termux. There is no cloud relay, remote desktop, user-operated server, or Gemini API key in this design. The bridge listens only on 127.0.0.1 and requires a one-time token.

## One-time setup on the phone

1. Install **Termux** from its official GitHub releases: https://github.com/termux/termux-app/releases
2. Open Termux and paste:

```sh
pkg update -y && pkg install -y curl python git
curl -fsSL https://antigravity.google/cli/install.sh | bash
export PATH="$HOME/.local/bin:$PATH"
agy --version
```

Google's Antigravity CLI changelog (v1.2.15, 2026-10-02) documents native Android Termux binaries. If the official installer does not recognize your device/architecture, stop here; do not apply unofficial binary patches.

3. Sign in with your own Google account:

```sh
export PATH="$HOME/.local/bin:$PATH"
agy acp --login
```

This uses the CLI's own supported authentication flow and your account's actual Antigravity entitlements.

4. Download and start the local bridge:

```sh
mkdir -p ~/gravity-pocket
curl -fL https://raw.githubusercontent.com/qiang1284779398-hue/LibreTV/main/tools/gravity-pocket-android/termux/acp_bridge.py -o ~/gravity-pocket/acp_bridge.py
python ~/gravity-pocket/acp_bridge.py --cwd "$HOME"
```

Keep Termux open. It prints a one-time token.

5. Open Gravity Pocket, enter:
   - Host: `127.0.0.1`
   - Port: `8765`
   - Token: the one-time token printed by Termux
   - Workspace: an absolute Termux path, e.g. `/data/data/com.termux/files/home/my-project`

Tap Connect. Then create a session and send a task.

## Security and limitations

- The Python bridge binds exclusively to loopback (127.0.0.1), not the LAN or Internet.
- The token is regenerated each time the bridge starts.
- The bridge launches the official `agy acp` subprocess; it does not extract private OAuth tokens or impersonate the desktop app.
- Agent permissions are still enforced by Antigravity. Review tool/command permission requests before approving.
- Android may stop Termux in the background. Exempt Termux from battery optimization if sessions are interrupted.
- This is an ACP client, not a binary copy of the desktop UI. ACP exposes agent messages, tool activity, diffs, and permission requests supported by the server.
- Antigravity CLI availability, model quota, and account eligibility remain controlled by Google. This app does not unlock paid features.

## Build

The GitHub Actions workflow builds a debug APK and uploads the raw `app-debug.apk` as the `gravity-pocket-app-debug` artifact.


## Current implementation status

The Android screen now speaks ACP JSON-RPC to the authenticated local bridge. It initializes the ACP connection, creates a workspace session, streams agent text/tool activity, and exposes permission option buttons. The APK build is being validated in GitHub Actions.


Build note: Android SDK packages are installed as separate comma-delimited entries by the Actions workflow.


The current workflow installs SDK packages using explicit sdkmanager arguments to avoid the action input parsing issue.


Build pipeline update: SDK setup no longer uses the failing setup-android package parser; it installs the required Android 35 SDK components directly with sdkmanager.
