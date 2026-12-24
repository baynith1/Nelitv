# NeliPlay for Windows PC (`NeliPlay.exe`)

**Your Home of Swahili Entertainment.**

This directory extends the existing NeliPlay Android Mobile & Android TV repository with a standalone Windows 10/11 (x64) desktop application without modifying existing Mobile or TV code.

## Architecture & Reused Systems
- **Runtime**: Electron (Chromium MSE + W3C ClearKey CDM) with `hls.js` + `shaka-player` for native playback of NeliPlay's MP4, HLS (`.m3u8`), and ClearKey MPEG-DASH (`.mpd`) Live TV streams.
- **Ad-Free & No Force Update Popup**: Desktop runs with `adsEnabled: false` and `forceUpdateEnabled: false` (force update popups remain Android Mobile/TV only).
- **Full Desktop Authentication (Me Page)**: Supports **Google Sign-In** (system-browser OAuth 2.0 + PKCE `S256` with loopback callback), **Email Login**, **Email Registration**, and **Password Reset** with password visibility toggles, backed by Firebase project `neliplay` (`app/google-services.json`) and encrypted locally with Windows DPAPI (`safeStorage`). Zero secrets in renderer.
- **Location & Regional Distribution**: On-demand Windows Location Services (`WinRT Geolocator` coarse country resolution, zero continuous tracking) + Cloudflare country-level IP geolocation fallback + manual country selection, mirroring Android `UserLocationManager.kt` rules (Azam Live TV strictly Tanzania `TZ`; Swahili narrated priority for `TZ`/`KE`).
- **Payments & Subscriptions**: Reuses NeliPlay's exact plans (`1,000 TSh` Daily, `3,000 TSh` Weekly, `10,000 TSh` Monthly) and existing backend (HarakaPay TZ Mobile Money via server proxy/env, Supabase `public.nelitv_subscriptions`, Firebase RTDB `nelitv_subscriptions`). Zero payment secrets are embedded in Electron; VIP unlocks only after authoritative backend verification.
- **Native Windows Notifications**: Supports all 8 categories with per-category Settings toggles, delivery when minimized or in System Tray, deduplication, and click-to-navigate back to the relevant page.
- **Midnight Business Rule**: Midnight content is strictly excluded from **Continue Watching** and ordinary recommendations/suggestions. Watch History behavior is preserved.
- **Strict Platform Release Separation**:
  - Header **Install Mobile App** QR popup strictly verifies and encodes the latest Android `.apk` URL from `baynith1/Nelitv` GitHub Releases.
  - Independent **Windows PC Auto-Updates** (`electron-updater` + SHA-256 verified `.exe` fallback) strictly check compatible Windows `.exe` / `latest.yml` assets and always require explicit user approval.

## Local Windows Development & Build

Prerequisites on Windows 10/11 x64: **Node.js 20 LTS**.

```powershell
cd desktop
npm install
npm test
npm run prepare-assets
npm start
```

To build the branded Windows 11 x64 NSIS Installer (`NeliPlay-Setup.exe`), Portable executable (`NeliPlay-Portable.exe`), `latest.yml`, and unpacked `NeliPlay.exe`:

```powershell
cd desktop
npm run build:win
```

Output is generated in `desktop/dist/`. See [`PUBLIC_DISTRIBUTION.md`](./PUBLIC_DISTRIBUTION.md) for the complete publishing, website embed (`website-download-snippet.html`), environment configuration, and Windows testing checklist.

## Configuration Environment Variables (No Hardcoded Secrets)

| Variable | Purpose |
| --- | --- |
| `NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID` | Google Cloud OAuth 2.0 **Desktop app** Client ID from Firebase project `neliplay` (enables Google Sign-In in system browser with PKCE — no client secret embedded). |
| `NELIPLAY_PAYMENT_BACKEND_URL` | Optional HTTPS base URL of your server-side HarakaPay payment proxy (keeps HarakaPay API key off-client while enabling direct TZ USSD push from PC). Without it, PC guides TZ users to `nelitv.online` and verifies paid numbers via Supabase/Firebase. |

## Automated GitHub Releases Build

Trigger `.github/workflows/build-windows.yml` via:
- Pushing a version tag (e.g. `v5.7.1`), or
- Running **Actions → Build NeliPlay Windows PC App → Run workflow** (optionally passing an existing release tag such as `v5.7.0` to attach the Windows installer alongside the Android APK without replacing the APK).
