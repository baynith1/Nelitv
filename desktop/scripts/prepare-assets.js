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

async function run() {
  for (const entry of brandSources) {
    if (fs.existsSync(entry.src)) {
      fs.copyFileSync(entry.src, entry.dest);
      console.log(`[prepare-assets] Copied ${path.basename(entry.dest)}`);
    } else {
      console.warn(`[prepare-assets] Missing optional source: ${entry.src}`);
    }
  }

  const iconSourcePng = fs.existsSync(path.join(assetsDir, "neli_logo.png"))
    ? path.join(assetsDir, "neli_logo.png")
    : path.join(assetsDir, "ic_launcher.png");

  const icoTarget = path.join(buildDir, "icon.ico");
  if (fs.existsSync(iconSourcePng)) {
    try {
      const pngToIco = require("png-to-ico");
      const icoBuffer = await pngToIco(iconSourcePng);
      fs.writeFileSync(icoTarget, icoBuffer);
      console.log(`[prepare-assets] Generated native Windows icon: ${icoTarget}`);
    } catch (err) {
      console.warn(
        `[prepare-assets] png-to-ico unavailable (${err.message}). Run 'npm ci' inside desktop/ before building Windows installer.`
      );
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
}

run().catch((err) => {
  console.error("[prepare-assets] Failed:", err);
  process.exit(1);
});
