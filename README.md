# ModHub (Minecraft 1.16.5 Fabric)

**ModHub** (`modid: modhub`) is a lightweight, client-side in-game mod browser and manager for Minecraft Java Edition 1.16.5 (Fabric Loader `>=0.14.21`, Fabric API `0.42.0+1.16`, Java 8 bytecode compatible).

## Features
- **Unified Modrinth + CurseForge Browser:** Search `1.16.5` Fabric mods across Modrinth API v2 and CurseForge Core API v1 (`modLoaderType=4`) with source (`All`, `Modrinth`, `CurseForge`) and category (`All`, `PvP / HUD`, `Optimization`, `Utility`, `Library`) filters.
- **Easy Access:** Press `Right Shift` (rebindable in Controls), run `/modhub` in chat, or click the **Mods Store** button on the Title Screen or Pause Screen.
- **One-Click Install & Auto-Dependencies:** Downloads matching `1.16.5` Fabric `.jar` files asynchronously into `.minecraft/mods` and recursively resolves required dependencies (skipping already-installed mods such as Fabric API).
- **Installed Mods Manager & Clean Exit:** Toggle `.jar` <-> `.jar.disabled`, delete mod files, and click **Close Game to Apply (N changes)** to cleanly exit Minecraft via `MinecraftClient.getInstance().scheduleStop()`.
- **Low-End GPU Friendly:** Uses standard `Screen`, `DrawableHelper.fill`, and `textRenderer.drawWithShadow` rendering with zero heavy OpenGL/shader calls.

## Building

### GitHub Actions (Recommended)
Push this repository to GitHub. `.github/workflows/build.yml` automatically compiles the mod with Gradle 8.5 + Java 17 (targeting Java 8 bytecode) and uploads the compiled `.jar` as a workflow artifact (`modhub-1.16.5-fabric`).

### Local Build
Requires JDK 17+ to run Gradle/Loom (compiled output targets Java 8 bytecode):
```bash
gradle build
```
The compiled mod JAR is generated in `build/libs/modhub-1.0.0.jar`.

## Configuration
Settings are saved to `.minecraft/config/modhub.json`:
```json
{
  "curseForgeApiKey": "",
  "autoDownloadDependencies": true,
  "maxResultsPerSource": 20
}
```
You can paste a free CurseForge API key (from `console.curseforge.com`) directly in the in-game **Settings** tab. When left blank, ModHub cleanly shows Modrinth results with a hint banner.
