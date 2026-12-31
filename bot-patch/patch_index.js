const fs = require("fs");
const path = require("path");

const idxPath = path.join(process.cwd(), "src", "index.js");
let idx = fs.readFileSync(idxPath, "utf8");

if (idx.includes("startOverlay(mabar, cfg.overlayPort || 3000, () => currentMabar);")) {
  idx = idx.replace(
    "startOverlay(mabar, cfg.overlayPort || 3000, () => currentMabar);",
    "startOverlay(mabar, cfg.overlayPort || 3000, () => currentMabar, music);"
  );
  fs.writeFileSync(idxPath, idx);
  console.log("updated src/index.js with music status");
} else if (idx.includes("startOverlay(mabar,")) {
  console.log("src/index.js sudah pakai startOverlay custom, cek parameter ke-4 = music");
} else {
  console.log("startOverlay belum ditemukan di src/index.js");
}
