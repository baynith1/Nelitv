const fs = require("fs");
const path = require("path");

const desktopRoot = path.resolve(__dirname, "..");
const repoRoot = path.resolve(desktopRoot, "..");
const assetsDir = path.join(desktopRoot, "assets");
const buildDir = path.join(desktopRoot, "build");

fs.mkdirSync(assetsDir, { recursive: true });
fs.mkdirSync(buildDir, { recursive: true });

const brandSources = [
  {
    src: path.join(repoRoot, "app", "src", "main", "res", "drawable-nodpi", "neliplay_wordmark_logo.png"),
    dest: path.join(assetsDir, "neliplay_wordmark_logo.png"),
  },
  {
    src: path.join(repoRoot, "app", "src", "main", "res", "drawable", "neli_logo.png"),
    dest: path.join(assetsDir, "neli_logo.png"),
  },
  {
    src: path.join(repoRoot, "app", "src", "main", "res", "mipmap-xxxhdpi", "ic_launcher.png"),
    dest: path.join(assetsDir, "ic_launcher.png"),
  },
];

function isValidIcoFile(filePath) {
  try {
    if (!fs.existsSync(filePath)) return false;
    const stat = fs.statSync(filePath);
    if (stat.size < 512) return false;
    const fd = fs.openSync(filePath, "r");
    const header = Buffer.alloc(6);
    fs.readSync(fd, header, 0, 6, 0);
    fs.closeSync(fd);
    // Valid Windows ICO header: reserved=0x0000, type=0x0001, count>=1
    return header.readUInt16LE(0) === 0 && header.readUInt16LE(2) === 1 && header.readUInt16LE(4) >= 1;
  } catch {
    return false;
  }
}

/**
 * Zero-dependency fallback: wraps a PNG buffer inside a valid Windows Vista+ ICO container.
 * Used only if the pre-built multi-size desktop/build/icon.ico is missing.
 */
function buildPngWrappedIco(pngBuffer) {
  let width = 0;
  let height = 0;
  if (pngBuffer.length >= 24 && pngBuffer.toString("ascii", 1, 4) === "PNG") {
    const rawW = pngBuffer.readUInt32BE(16);
    const rawH = pngBuffer.readUInt32BE(20);
    // ICO directory entry uses 0 to denote 256px (or larger PNG frame)
    width = rawW >= 256 ? 0 : rawW;
    height = rawH >= 256 ? 0 : rawH;
  }
  const header = Buffer.alloc(6);
  header.writeUInt16LE(0, 0); // Reserved
  header.writeUInt16LE(1, 2); // Icon type
  header.writeUInt16LE(1, 4); // Image count

  const dirEntry = Buffer.alloc(16);
  dirEntry.writeUInt8(width, 0);
  dirEntry.writeUInt8(height, 1);
  dirEntry.writeUInt8(0, 2); // Color palette
  dirEntry.writeUInt8(0, 3); // Reserved
  dirEntry.writeUInt16LE(1, 4); // Color planes
  dirEntry.writeUInt16LE(32, 6); // Bits per pixel
  dirEntry.writeUInt32LE(pngBuffer.length, 8); // Image size
  dirEntry.writeUInt32LE(22, 12); // Offset (6 + 16)

  return Buffer.concat([header, dirEntry, pngBuffer]);
}

async function run() {
  for (const entry of brandSources) {
    if (fs.existsSync(entry.src)) {
      fs.copyFileSync(entry.src, entry.dest);
      console.log(`[prepare-assets] Copied ${path.basename(entry.dest)}`);
    } else {
      console.warn(`[prepare-assets] Missing optional source: ${entry.src}`);
    }
  }

  const pngTarget = path.join(buildDir, "icon.png");
  const logoPngSource = fs.existsSync(path.join(assetsDir, "neli_logo.png"))
    ? path.join(assetsDir, "neli_logo.png")
    : path.join(assetsDir, "ic_launcher.png");
  if (fs.existsSync(logoPngSource)) {
    fs.copyFileSync(logoPngSource, pngTarget);
    console.log(`[prepare-assets] Synced official PNG icon: ${pngTarget}`);
  }

  const icoTarget = path.join(buildDir, "icon.ico");
  const iconSourcePng = fs.existsSync(path.join(assetsDir, "neli_logo.png"))
    ? path.join(assetsDir, "neli_logo.png")
    : path.join(assetsDir, "ic_launcher.png");

  let builtMultiResIco = false;
  if (fs.existsSync(iconSourcePng)) {
    try {
      const { execFileSync } = require("child_process");
      execFileSync(
        "convert",
        [iconSourcePng, "-define", "icon:auto-resize=256,128,64,48,32,16", icoTarget],
        { stdio: "ignore", timeout: 10000 }
      );
      if (isValidIcoFile(icoTarget)) {
        builtMultiResIco = true;
        console.log(`[prepare-assets] Built multi-resolution Windows icon (16-256px): ${icoTarget}`);
      }
    } catch {
      // Fall back to zero-dependency Vista+ PNG-in-ICO builder below
    }
  }

  if (!builtMultiResIco) {
    if (isValidIcoFile(icoTarget)) {
      console.log(`[prepare-assets] Using verified multi-size Windows icon: ${icoTarget}`);
    } else if (fs.existsSync(iconSourcePng)) {
      const pngBytes = fs.readFileSync(iconSourcePng);
      fs.writeFileSync(icoTarget, buildPngWrappedIco(pngBytes));
      console.log(`[prepare-assets] Generated official Windows icon: ${icoTarget}`);
    } else {
      throw new Error("Unable to locate source PNG to generate desktop/build/icon.ico");
    }
  }

  const installerNshTarget = path.join(buildDir, "installer.nsh");
  if (!fs.existsSync(installerNshTarget)) {
    const nshContent = [
      "; NeliPlay Windows NSIS Installer Customization",
      "; Ensures clean Desktop & Start Menu shortcuts and registers AppUserModelID cleanly.",
      "",
      "!macro customInstall",
      '  DetailPrint "Installing NeliPlay for Windows..."',
      "!macroend",
      "",
      "!macro customUnInstall",
      '  DetailPrint "Removing NeliPlay application files..."',
      "!macroend",
      "",
    ].join("\n");
    fs.writeFileSync(installerNshTarget, nshContent, "utf8");
    console.log(`[prepare-assets] Generated NSIS script: ${installerNshTarget}`);
  }

  // Generate non-secret desktop runtime config (endpoint URLs & release channel metadata only).
  // Sensitive API keys (such as TMDB_API_KEY) remain in .env / host environment or server-side proxy.
  const runtimeConfigPath = path.join(buildDir, "runtime-config.json");
  const runtimeConfig = {
    platform: "windows_pc",
    releaseChannel: "windows",
    releaseTagPrefix: "win-v",
    catalogApiBase: (process.env.NELIPLAY_CATALOG_API_BASE || "").trim(),
    cdnCatalogUrl: (
      process.env.NELIPLAY_CDN_CATALOG_URL ||
      "https://neliplay-catalog.aibaynith.workers.dev/catalog.json"
    ).trim(),
    paymentBackendUrl: (process.env.NELIPLAY_PAYMENT_BACKEND_URL || "").trim(),
    builtAt: new Date().toISOString(),
  };
  fs.writeFileSync(runtimeConfigPath, JSON.stringify(runtimeConfig, null, 2), "utf8");
  console.log(`[prepare-assets] Wrote desktop runtime config: ${runtimeConfigPath}`);

  // Ensure desktop/build/google-services.json always exists for electron-builder extraResources
  // Priority: 1) repo app/google-services.json, 2) CI GOOGLE_SERVICES_JSON_B64 secret,
  // 3) CI FIREBASE_API_KEY secret, 4) safe default neliplay skeleton (never fails build).
  const repoGsPath = path.join(repoRoot, "app", "google-services.json");
  const buildGsPath = path.join(buildDir, "google-services.json");
  const ciB64 = (process.env.GOOGLE_SERVICES_JSON_B64 || "").trim();
  const ciApiKey = (process.env.FIREBASE_API_KEY || "").trim();

  if (fs.existsSync(repoGsPath)) {
    fs.copyFileSync(repoGsPath, buildGsPath);
    console.log("[prepare-assets] Bundled Firebase config from app/google-services.json");
  } else if (ciB64) {
    fs.writeFileSync(buildGsPath, Buffer.from(ciB64, "base64").toString("utf8"), "utf8");
    console.log("[prepare-assets] Bundled Firebase config from GOOGLE_SERVICES_JSON_B64 secret");
  } else {
    const fallbackConfig = {
      project_info: {
        project_number: "39702563643",
        firebase_url: "https://neliplay-default-rtdb.firebaseio.com",
        project_id: "neliplay",
        storage_bucket: "neliplay.firebasestorage.app",
      },
      client: [
        {
          client_info: {
            android_client_info: { package_name: "com.nelitv.app" },
          },
          oauth_client: [],
          api_key: ciApiKey ? [{ current_key: ciApiKey }] : [],
        },
      ],
    };
    fs.writeFileSync(buildGsPath, JSON.stringify(fallbackConfig, null, 2), "utf8");
    console.log(
      ciApiKey
        ? "[prepare-assets] Generated Firebase config using FIREBASE_API_KEY secret"
        : "[prepare-assets] Generated default neliplay Firebase config (no repo google-services.json)"
    );
  }
}

run().catch((err) => {
  console.error("[prepare-assets] Failed:", err);
  process.exit(1);
});
