# NovaCraft (v1.2.0)

A sandbox voxel game engine built in **Kotlin**, **Jetpack Compose**, and **OpenGL ES 3.0 / 2.0** for Android, crafted by **Astara Studios**.

---

## Features

- **Custom Voxel Engine (OpenGL ES 3.0 / 2.0)**
  - Chunk-based terrain generation (`Flat`, `Classic` hills, trees, lakes, and cave/ore layers) with asynchronous chunk mesh building and VBO management.
  - Dual-channel voxel lighting (sky light + warm emissive block light for Torches, Glowstone, Redstone Lamps, and Furnaces), per-vertex ambient occlusion, and dynamic day/night sky with drifting multi-tier cumulus clouds.
  - First-person viewmodel with smooth walk bobbing and swing animations, plus Third-Person Back and Third-Person Front character cameras.

- **Authentic 3D Items, Blocks & Redstone Mechanics**
  - Redesigned pixel-art textures, centered isometric inventory icons, and matching multi-part **3D held & dropped models** for Torches, Redstone Torches, Levers, Repeaters, Chests, Oak Doors, Oak Trapdoors, Oak Fences, Fence Gates, Stone Buttons, and Pressure Plates.
  - Full **Redstone circuit system**: 2D pixel-art Redstone Dust trails with strict 15-block signal decay, 3D Repeaters with 1–4 tick delay and signal boost back to 15, smooth animated Pistons and Sticky Pistons, Redstone Lamps, TNT, and interactive doors/gates/trapdoors.
  - Interactive redesigned **Chest** (with animated opening/closing lid), **Crafting Table (3x3)**, **2x2 Crafting**, **Furnace smelting**, tool durability, and mining tiers.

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

# Build Debug & Release packages
./gradlew :app:assembleDebug :app:assembleRelease --no-daemon
```

---

## Releases & Changelogs

All version changelogs and downloadable APKs are published on **[GitHub Releases](https://github.com/NovaCraftKotlin/NovaCraft/releases)** rather than in this README.

> **Installing on Android / Samsung devices:** If you see a package parsing or conflict error when updating, completely uninstall any older build signed with a different key, make sure the APK downloaded completely, and allow *Install unknown apps* for your browser or **My Files** app.
