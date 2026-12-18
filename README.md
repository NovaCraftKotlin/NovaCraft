# NovaCraft (v1.1.5)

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

## Changelog Highlights (1.1.5 - Part 5)
- **Gold Ore App Icon:** Replaced launcher icon across adaptive and density mipmaps with a Gold Ore block icon featuring **NovaCraft** centered across the face.
- **Real-Time Still Camera Main Menu:** Replaced the static menu image with a live OpenGL ES 3D still-camera world backdrop with drifting volumetric clouds and day/night lighting synced automatically to the device's real local time.

## Changelog Highlights (1.1.5 - Part 4)
- **GitHub Releases Update Check:** Main Menu automatically checks `NovaCraftKotlin/NovaCraft` GitHub Releases on launch, compares release tags against the installed version, and displays a **"Please update the game"** prompt & clickable banner linking straight to the latest release when a newer version drops.

## Changelog Highlights (1.1.5 - Part 3)
- **SurfaceView Resolution Fix:** Pre-configured scaled Graphics Quality surface resolution before surface creation and synchronized GL thread resets on quality changes to prevent `BLASTBufferQueue` buffer size rejections.
- **Redesigned 3D Cows & Cow Spawn Egg:** Upgraded Cows with a new mottled `64x64` texture, protruding 3D muzzle snout, flared twitching ears, tilted horns, 4-teat udder, and animated swishing tail, plus a craftable/creative **Cow Spawn Egg** item with a 3D extruded model.
- **More Advanced Sounds:** Added multi-variant resonant acoustic Foley with non-repeating playback, plus new water plunge splashes, air swings, cow hoof steps, nearby lit furnace crackle, and spawn egg chimes.
- **In-Game HUD Polish:** Added a compact top-left coordinate & day/night indicator pill, quick top-right Camera Perspective cycle button, Canvas-drawn crisp D-Pad & Jump vectors (with flight highlight), floating held-item nameplate, and an obsidian-beveled hotbar with full `48.dp` touch targets.

## Changelog Highlights (1.1.5 - Part 2)
- **Classic Steve Default Skin:** Set the classic uploaded Steve `64x64` texture as the built-in default player skin across the Main Menu, Pause screen, Inventory paper doll, Skin Studio, first-person hand, and third-person avatar.
- **Authentic 14w07a Block Texture Atlas:** Upgraded world terrain, ore, wood, plant, foliage, wool, TNT, crack stages, and redstone block tiles to authentic `16x16` textures from the classic `14w07a` texture atlas.
- **Full Procedural Sound Engine & Audio Settings:** Added zero-permission synthesized SFX for footsteps by surface material, jumping and landing, mining hits, breaking/placing blocks, doors/trapdoors/gates, chests, levers/buttons/repeaters/pressure plates, pistons, flint & steel + TNT fuses/explosions, item pickups, eating food, cow sounds, crafting/smelting completion, and UI clicks, with Sound Effects & Master Volume controls in Settings.

## Changelog Highlights (1.1.5 - Part 1)
- **Full 3D Repeater:** Upgraded Redstone Repeater to a true 3D model in the world, inventory icon, and held/dropped view with moving delay torch and bedrock lock bar.
- **Redstone 15-Block Range & Repeater Extension:** Enforced strict 15-block Redstone Dust signal decay and clean unidirectional Repeater signal restoration back to 15.
- **Smooth Pistons & Zero-Freeze Engine:** Added smooth animated Piston head and pushed/pulled block sliding alongside unboxed lighting optimizations that eliminate piston placement/toggle freezes.
- **Animated 3D Chest Redesign:** Redesigned Chest to an inset 3D timber-and-iron chest with protruding latch and smooth lid opening/closing animation.
- **Modernized Items & Functional Block UIs:** Upgraded old item/tool/mechanism pixel-art textures and redesigned Chest, Crafting Table, and Furnace dialogs.

## Changelog Highlights (1.1.4)
- **Inventory Icon Centering:** Auto-centered full cubes, 3D mechanisms, and 2D item sprites inside inventory and hotbar slots with zero bottom clipping.
- **3D Held & Dropped Item Models:** Added matching multi-part 3D models in first-person hand, third-person hand, and world drops for Doors, Trapdoors, Fences, Fence Gates, Levers, Torches, Redstone Torches, Buttons, and Pressure Plates.
- **Main Menu 3D Character Card:** Replaced the 2D paper doll with a standing interactive 3D character on the right, player nameplate on top, and **Skin Editor** button at the bottom.
- **GitHub Documentation:** Added project README.
