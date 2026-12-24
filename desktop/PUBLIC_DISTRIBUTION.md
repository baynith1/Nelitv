# NeliPlay for Windows PC — Public Distribution, Release Publishing & End-User Guide

Tagline: **Your Home of Swahili Entertainment.**

---

## 1. End-User Installation (No Technical Tools Required)

Ordinary Windows users **never** need Node.js, npm, Git, or a terminal.

1. Visit **https://nelitv.online** (or **GitHub Releases**: `https://github.com/baynith1/Nelitv/releases`) and click **Download for Windows (x64 .exe)**.
2. Double-click **`NeliPlay-Setup.exe`** (or run **`NeliPlay-Portable.exe`** for portable use without installation).
3. Follow the NeliPlay NSIS installation wizard:
   - Installs per-user by default (no administrator password required).
   - Creates **Desktop** and **Start Menu** shortcuts with the official NeliPlay icon.
   - Does **not** enable auto-start on Windows boot.
   - Uninstalling cleanly removes app files while preserving user settings and downloaded media.
4. Launch **NeliPlay** from the Desktop or Start Menu.

### Windows SmartScreen Note (Until Code-Signing Certificate Is Added)
If Windows Defender SmartScreen displays *"Windows protected your PC"* on an unsigned build:
1. Click **More info**.
2. Verify the installer filename matches the official release (`NeliPlay-Setup.exe` / `NeliPlay-Portable.exe`) and SHA-256 hash in `SHA256SUMS-windows.txt`.
3. Click **Run anyway**.

*(For production public release, add a Windows EV / OV Authenticode certificate or Azure Trusted Signing secret to `.github/workflows/build-windows.yml` so SmartScreen recognizes NeliPlay automatically.)*

---

## 2. How to Produce & Publish `NeliPlay.exe` + Windows Installer

> **Important:** The Windows `.exe` installer and `latest.yml` auto-update metadata **must** be built on a **Windows 10/11 (x64)** machine or via the **GitHub Actions `windows-latest` workflow** (`.github/workflows/build-windows.yml`).

### Option A: Automated Build via GitHub Actions (Recommended)

1. Configure repository secrets in **GitHub → Settings → Secrets and variables → Actions**:
   - `NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID` *(required for Google Sign-In on Windows PC — create a **Desktop app** OAuth 2.0 Client ID in Google Cloud Console for Firebase project `neliplay`)*
   - `NELIPLAY_PAYMENT_BACKEND_URL` *(optional — HTTPS base URL of your NeliPlay server-side HarakaPay proxy so direct USSD push runs from PC without exposing API keys in the desktop client)*
2. Bump `"version"` in `desktop/package.json` and `APP_IDENTITY.version` in `desktop/src/main/platformConfig.js` (e.g. `5.7.1`).
3. Commit and push a Git tag or trigger manually:
   ```bash
   git tag v5.7.1
   git push origin v5.7.1
   ```
   Or go to **GitHub → Actions → Build NeliPlay Windows PC App → Run workflow** (optionally pass an existing release tag such as `v5.7.0` to attach the Windows installer alongside the Android `.apk` without replacing the `.apk`).
4. The `windows-latest` runner automatically:
   - Installs dependencies (`npm install`)
   - Runs automated desktop unit tests (`npm test`)
   - Copies official NeliPlay brand assets & generates `desktop/build/icon.ico` (`npm run prepare-assets`)
   - Builds `NeliPlay-Setup.exe`, `NeliPlay-Portable.exe`, `.blockmap`, `latest.yml`, and `SHA256SUMS-windows.txt`
   - Attaches all Windows assets to the GitHub Release.

### Option B: Build Locally on a Windows 10/11 (x64) Machine

Prerequisites: **Node.js 20 LTS** on Windows 10/11 x64.

```powershell
cd desktop
npm install
npm test
npm run prepare-assets

# Optional: enable Google Desktop Sign-In & direct USSD backend proxy
$env:NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID="YOUR_DESKTOP_OAUTH_CLIENT_ID.apps.googleusercontent.com"
# $env:NELIPLAY_PAYMENT_BACKEND_URL="https://your-neliplay-payment-proxy.example.com"

# Launch desktop app locally to test
npm start

# Build branded Windows 11 x64 NSIS Installer + Portable exe + latest.yml in desktop\dist\
npm run build:win
```

Generated artifacts in `desktop\dist\`:
- `NeliPlay-Setup.exe` (public Windows 11 NSIS installer)
- `NeliPlay-Portable.exe` (standalone Windows 11 portable executable)
- `NeliPlay-Setup.exe.blockmap` (differential update blockmap)
- `latest.yml` (`electron-updater` feed metadata with SHA-512 checksum)
- `win-unpacked\NeliPlay.exe` (unpacked executable for direct testing)

---

## 3. Windows Release Testing Checklist (Run on Windows 10/11)

Before marking a release public, verify on Windows 10/11:
1. **Installer & Uninstall**: Run `NeliPlay-Setup.exe`, confirm Desktop/Start Menu icons, confirm `NeliPlay.exe` launches cleanly, and confirm app does **not** appear in Windows Startup Apps.
2. **Navigation & Media**: Launch into Home, verify Movies, Series, Short TV, Live TV (HLS + ClearKey DASH), Search (`Ctrl+K` / `/`), Picture-in-Picture (`P`), Library (Downloads/Watched/Watch History/Saved), and Me.
3. **Midnight Rule**: Watch a Midnight title for >10 seconds → confirm it does **NOT** appear in Home Continue Watching, and **DOES** appear normally in Library → Watch History.
4. **Google & Email Authentication (Me Page)**: Test **Continue with Google** (system browser OAuth + PKCE), **Email Login**, **Create Account**, **Reset Password**, password visibility toggles, restart persistence (Windows DPAPI), and **Log Out**.
5. **Location & Regional Distribution**:
   - In **Me → Settings → Location**, click **Detect via Windows Location**.
   - Test with Windows Location Services **ON** and **OFF** (confirm graceful IP fallback and manual country dropdown work, and Azam Live TV channels appear for Tanzania `TZ` and hide outside `TZ`).
6. **Payments & Subscriptions**:
   - Confirm exact plans (`1,000 TSh`, `3,000 TSh`, `10,000 TSh`) and region-based methods appear.
   - Verify a paid Tanzania phone number via **Verify Access** (Supabase / Firebase backend) and confirm unpaid/pending orders never unlock VIP.
7. **Native Windows Notifications**:
   - Minimize NeliPlay (or send to System Tray) and trigger **Send Test** or finish a download.
   - Confirm native Windows toast appears with the NeliPlay icon and clicking it restores NeliPlay and navigates to the relevant page.
8. **Independent Auto-Updater & Android QR Separation**:
   - Header **Install Mobile App** opens QR pointing strictly to the latest Android `.apk` release.
   - **Check for Updates** in Settings checks strictly for Windows `.exe` / `latest.yml` (never `.apk`, never shows a forced update popup), shows release notes, and waits for explicit user approval.

---

## 4. Embedding on the Official Website

Copy `/desktop/website-download-snippet.html` into your `nelitv.online` / `nelitv.web.app` download page. It dynamically resolves the latest verified Windows `.exe` installer and separates it cleanly from the Android `.apk` download link.
