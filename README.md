# ModHub (Minecraft 1.16.5 Fabric)

**ModHub** (`modid: modhub`) is a lightweight, client-side in-game mod browser and manager for Minecraft Java Edition 1.16.5 (Fabric Loader `>=0.14.21`, Yarn `1.16.5+build.10`, Fabric API `0.42.0+1.16`, Java 8 bytecode compatible).

## Features
- **Dark-Glassmorphic Sidebar UI:** Translucent slate backdrop, cyan-to-indigo top accent bar, left navigation sidebar (**Discover Store**, **Installed Mods**, **Settings & API**) with live count badges, hover-elevated cards, smooth-sliding `ON/OFF` toggle pills, and a pulsing crimson **Close & Apply (N)** exit button.
- **Asynchronous Mod Icons & Thumbnails (`ModIconCache`):** Loads Modrinth (`icon_url`), CurseForge (`logo.thumbnailUrl`), and local `.jar` icons (`fabric.mod.json` `"icon"`) on a background thread pool, scales them to `<=64x64` to keep VRAM usage low on Intel HD 3000, and displays gradient monogram badges while loading.
- **Unified Modrinth + CurseForge Browser:** Search `1.16.5` Fabric mods across Modrinth API v2 and CurseForge Core API v1 (`modLoaderType=4`) with source (`All`, `Modrinth`, `CurseForge`) and category (`All`, `PvP / HUD`, `Optimization`, `Utility`, `Library`) filters.
- **One-Click Install & Auto-Dependencies:** Downloads matching `1.16.5` Fabric `.jar` files asynchronously into `.minecraft/mods` with an animated progress bar inside the **Install** button and recursive dependency resolution (skipping already-installed mods).
- **Easy Access:** Press `Right Shift` (rebindable in Controls), run `/modhub` in chat, or click **Mods Store** on the Title Screen or Pause Screen.

## Building

### GitHub Actions (Recommended)
Push this repository to GitHub. `.github/workflows/build.yml` compiles the mod with Gradle 8.5 + Java 17 (targeting Java 8 bytecode) and uploads the compiled `.jar` artifact (`modhub-1.16.5-fabric`).

### Local Build
Requires JDK 17+ to run Gradle/Loom (compiled output targets Java 8 bytecode):
```bash
gradle build
```
The compiled mod JAR is generated in `build/libs/modhub-1.0.0.jar`.

## Configuration
Settings are stored in `.minecraft/config/modhub.json`:
```json
{
  "curseForgeApiKey": "",
  "autoDownloadDependencies": true,
  "maxResultsPerSource": 20
}
```
Paste a free CurseForge API key (from `console.curseforge.com`) in **Settings & API** to enable CurseForge search alongside Modrinth.
