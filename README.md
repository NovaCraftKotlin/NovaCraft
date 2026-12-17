# NovaCraft (v1.1.4)

A sandbox voxel game engine built in **Kotlin**, **Jetpack Compose**, and **OpenGL ES 3.0 / 2.0** for Android, crafted by **Astara Studios**.

---

## Features

- **Custom Voxel Engine (OpenGL ES 3.0 / 2.0)**
  - Chunk-based terrain generation (`Flat`, `Classic` hills, trees, lakes, and cave/ore layers) with asynchronous chunk mesh building and VBO management.
  - Dual-channel voxel lighting (sky light + warm emissive block light for Torches, Glowstone, Redstone Lamps, and Furnaces), per-vertex ambient occlusion, and dynamic day/night sky with drifting multi-tier cumulus clouds.
  - First-person viewmodel with smooth walk bobbing and swing animations, plus Third-Person Back and Third-Person Front character cameras.

- **Authentic 3D Items, Blocks & Redstone Mechanics**
  - Redesigned pixel-art textures, centered isometric inventory icons, and matching multi-part **3D held & dropped models** for Torches, Redstone Torches, Levers, Oak Doors, Oak Trapdoors, Oak Fences, Fence Gates, Stone Buttons, and Pressure Plates.
  - Full **Redstone circuit system**: 2D pixel-art Redstone Dust trails with 15-block signal decay, Repeaters with delay and signal boost, Pistons and Sticky Pistons, Redstone Lamps, TNT, and interactive doors/gates/trapdoors.
  - Interactive **Chest**, **Crafting Table (3x3)**, **2x2 Crafting**, **Furnace smelting**, tool durability, and mining tiers.

- **Interactive 3D Character & Skin Studio**
  - Live interactive 3D character showcase right on the Main Menu with player nameplate on top, touch-drag 360° rotation, and a dedicated **Skin Editor** button.
  - Import custom `64x64` / `64x32` Minecraft skin PNGs or edit player identity cleanly inside the Skin Studio.

- **External `games/novacraft` Storage**
  - Automatically initializes `games/novacraft/worlds` and `games/novacraft/skins` on external storage (with permission prompt on first launch).
  - Custom skins are stored as Base64-encoded `.txt` files so your phone photo gallery never fills up with skin textures.

---

## Controls

| Action | Control |
| :--- | :--- |
| Move | On-screen D-pad |
| Look Around | Drag anywhere on the viewport |
| Jump / Fly | Jump button (double-tap to toggle creative flight) |
| Mine / Attack | Hold or tap Mine / Crosshair interaction |
| Place Block / Use Mechanism | Tap Place / Interact |
| Switch Hotbar / Inventory | Tap hotbar slots or open the Inventory bag button |
| Rotate 3D Character Preview | Touch-drag on the character model |

---

## Building from Source

### Requirements
- **JDK 21**
- **Android SDK** (`compileSdk 36`, `minSdk 24`, `targetSdk 36`)
- **Gradle 8+** (via `./gradlew`)

### Commands

```bash
# Run unit & regression tests
./gradlew :app:testDebugUnitTest --no-daemon

# Build Debug & Release APKs
./gradlew :app:assembleDebug :app:assembleRelease --no-daemon
```

### Automated Releases (GitHub Actions)
Pushes to `main` / `master` or version tags (`v*`) automatically run `:app:testDebugUnitTest`, build both signed `NovaCraft-<version>-release.apk` and `NovaCraft-<version>-debug.apk` packages, and publish them to GitHub Releases.

---

## Changelog Highlights (1.1.4)
- **Inventory Icon Centering:** Auto-centered full cubes, 3D mechanisms, and 2D item sprites inside inventory and hotbar slots with zero bottom clipping.
- **3D Held & Dropped Item Models:** Added matching multi-part 3D models in first-person hand, third-person hand, and world drops for Doors, Trapdoors, Fences, Fence Gates, Levers, Torches, Redstone Torches, Buttons, and Pressure Plates.
- **Main Menu 3D Character Card:** Replaced the 2D paper doll with a standing interactive 3D character on the right, player nameplate on top, and **Skin Editor** button at the bottom.
- **GitHub Documentation:** Added project README.
