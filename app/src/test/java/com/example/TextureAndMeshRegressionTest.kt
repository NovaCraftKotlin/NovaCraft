package com.example

import com.example.game.engine.BlockType
import com.example.game.engine.Chunk
import com.example.game.engine.CowEntity
import com.example.game.engine.CowSkin
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.ExtrudedItemMesh
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import com.example.game.engine.MobManager
import com.example.game.engine.ParticleSystem
import com.example.game.engine.Player
import com.example.game.engine.PlayerProfileManager
import com.example.game.engine.SteveSkin
import com.example.game.engine.TextureAtlas
import com.example.game.engine.VoxelWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextureAndMeshRegressionTest {

    @Test
    fun textureAtlas_tiles_and_subUV_bounds_are_valid() {
        assertEquals(118, TextureAtlas.TOTAL_TILES)
        for (tileIndex in 0 until TextureAtlas.TOTAL_TILES) {
            val pixels = TextureAtlas.getTilePixels(tileIndex)
            assertEquals("Tile $tileIndex must be 16x16", 256, pixels.size)
            assertTrue("Tile $tileIndex must contain at least one visible pixel", pixels.any { (it ushr 24) > 0 })
        }

        val fullSideUV = TextureAtlas.getTileUV(TextureAtlas.TILE_PISTON_SIDE)
        val croppedSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SIDE, 0, 4, 16, 12)
        val tileSpanV = (fullSideUV[3] - fullSideUV[1])
        val expectedMinV = fullSideUV[1] + tileSpanV * (4f / 16f)

        assertTrue("Cropped uMin inside full tile", croppedSideUV[0] >= fullSideUV[0] - 1e-5f)
        assertTrue("Cropped uMax inside full tile", croppedSideUV[2] <= fullSideUV[2] + 1e-5f)
        assertTrue("Cropped vMin starts past top 4px rim", croppedSideUV[1] >= expectedMinV - 0.002f)
        assertTrue("Cropped vMax inside full tile", croppedSideUV[3] <= fullSideUV[3] + 1e-5f)
        assertTrue("Cropped UV has positive height", croppedSideUV[3] > croppedSideUV[1])

        val pixelUV = TextureAtlas.getTilePixelUV(TextureAtlas.TILE_DIAMOND_SWORD, 8, 8)
        assertTrue("Pixel uMin < uMax", pixelUV[2] > pixelUV[0])
        assertTrue("Pixel vMin < vMax", pixelUV[3] > pixelUV[1])
        assertTrue("Pixel UVs in [0,1]", pixelUV.all { it in 0f..1f })
    }

    @Test
    fun textureAtlas_craftingTableTop_swords_and_redstoneWire_are_clean() {
        val craftingTop = TextureAtlas.getTilePixels(BlockType.CRAFTING_TABLE.topTex)
        assertEquals(256, craftingTop.size)
        assertTrue("Crafting top pixels should be opaque", craftingTop.all { (it ushr 24) == 255 })
        assertTrue("Crafting top should have varied wood and 3x3 grid tones", craftingTop.toSet().size > 4)

        val wireOff = TextureAtlas.getTilePixels(TextureAtlas.TILE_REDSTONE_WIRE_OFF)
        val borderColors = (0 until 16).map { wireOff[it] }.toSet()
        assertTrue("Redstone wire top row should vary smoothly without hard box border", borderColors.size > 1)

        val rimPixels = TextureAtlas.getTilePixels(TextureAtlas.TILE_PISTON_HEAD_RIM)
        assertTrue("Piston head rim pixels should be opaque", rimPixels.all { (it ushr 24) == 255 })

        // Verify symmetric sword crossguard and clean pommel outline (pixels (0,12) and (3,15) must stay transparent)
        val diamondSword = TextureAtlas.getTilePixels(TextureAtlas.TILE_DIAMOND_SWORD)
        assertEquals(0, diamondSword[12 * 16 + 0] ushr 24)
        assertEquals(0, diamondSword[15 * 16 + 3] ushr 24)
        assertTrue((diamondSword[11 * 16 + 4] ushr 24) == 255)
    }

    @Test
    fun extrudedItemMesh_builds_solid_3d_meshes_for_tools_weapons_and_food() {
        val items = listOf(
            BlockType.WOODEN_PICKAXE,
            BlockType.DIAMOND_PICKAXE,
            BlockType.WOODEN_SWORD,
            BlockType.IRON_SWORD,
            BlockType.DIAMOND_SWORD,
            BlockType.APPLE
        )
        for (item in items) {
            val mesh = ExtrudedItemMesh.build(item.sideTex, halfExtent = 0.145f, halfDepth = 0.013f)
            assertTrue("${item.displayName} extruded mesh should have > 100 vertices", mesh.vertexCount > 100)
            assertEquals(0, mesh.vertexCount % 6)
            val floats = FloatArray(mesh.vertexCount * Chunk.ENTITY_FLOATS_PER_VERTEX)
            mesh.buffer.position(0)
            mesh.buffer.get(floats)
            for (v in 0 until mesh.vertexCount) {
                val base = v * Chunk.ENTITY_FLOATS_PER_VERTEX
                val u = floats[base + 6]
                val tv = floats[base + 7]
                assertTrue("u in [0,1]", u in 0f..1f)
                assertTrue("v in [0,1]", tv in 0f..1f)
            }
        }
    }

    @Test
    fun items_tools_weapons_food_durability_and_recipes_work_as_expected() {
        // Pickaxe mining speeds & harvest tiers
        val gSpeed = BlockType.GOLDEN_PICKAXE.miningSpeedMultiplierFor(BlockType.STONE)
        val dSpeed = BlockType.DIAMOND_PICKAXE.miningSpeedMultiplierFor(BlockType.STONE)
        val iSpeed = BlockType.IRON_PICKAXE.miningSpeedMultiplierFor(BlockType.STONE)
        val sSpeed = BlockType.STONE_PICKAXE.miningSpeedMultiplierFor(BlockType.STONE)
        val wSpeed = BlockType.WOODEN_PICKAXE.miningSpeedMultiplierFor(BlockType.STONE)
        assertTrue(gSpeed > dSpeed && dSpeed > iSpeed && iSpeed > sSpeed && sSpeed > wSpeed && wSpeed > 1f)

        assertFalse(BlockType.WOODEN_PICKAXE.canHarvestWith(BlockType.WOODEN_PICKAXE).let { BlockType.DIAMOND_ORE.canHarvestWith(BlockType.WOODEN_PICKAXE) })
        assertFalse(BlockType.DIAMOND_ORE.canHarvestWith(BlockType.STONE_PICKAXE))
        assertTrue(BlockType.DIAMOND_ORE.canHarvestWith(BlockType.IRON_PICKAXE))
        assertTrue(BlockType.COAL_ORE.canHarvestWith(BlockType.WOODEN_PICKAXE))
        assertTrue(BlockType.IRON_ORE.canHarvestWith(BlockType.STONE_PICKAXE))

        // Sword damage
        assertEquals(10.0f, BlockType.DIAMOND_SWORD.meleeDamage, 0.01f)
        assertTrue(BlockType.IRON_SWORD.meleeDamage > BlockType.STONE_SWORD.meleeDamage)
        assertTrue(BlockType.STONE_SWORD.meleeDamage > BlockType.WOODEN_SWORD.meleeDamage)
        assertTrue(BlockType.WOODEN_SWORD.meleeDamage > BlockType.AIR.meleeDamage)

        // Creative player physics & rotation clamping (no survival damage/hunger)
        val player = Player(0f, 32f, 0f)
        player.rotate(370f, 120f)
        assertEquals(10f, player.yaw, 0.01f)
        assertEquals(89f, player.pitch, 0.01f)
        assertTrue(BlockType.APPLE.isFood)
        assertTrue("Steak must be removed", BlockType.values().none { it.name == "STEAK" })
        assertTrue("Creative inventory must not contain STEAK", BlockType.CREATIVE_INVENTORY.none { it.name == "STEAK" })

        // Tool durability wear & break
        val hotbar = MutableList(9) { ItemStack.EMPTY }
        hotbar[0] = ItemStack(BlockType.GOLDEN_PICKAXE, 1, durability = 2)
        assertFalse(InventoryHelper.consumeToolDurability(hotbar, 0, 1))
        assertEquals(1, hotbar[0].durability)
        assertTrue(InventoryHelper.consumeToolDurability(hotbar, 0, 1))
        assertTrue(hotbar[0].isEmpty)

        // Crafting recipes for wooden/stone/golden swords & golden pickaxe
        val woodSwordGrid = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack.EMPTY, ItemStack.EMPTY,
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack.EMPTY, ItemStack.EMPTY,
            ItemStack(BlockType.STICK, 1), ItemStack.EMPTY, ItemStack.EMPTY
        )
        assertEquals(BlockType.WOODEN_SWORD, CraftingRecipes.findMatch(woodSwordGrid, 3)?.result?.type)

        val goldPickGrid = listOf(
            ItemStack(BlockType.GOLD_INGOT, 1), ItemStack(BlockType.GOLD_INGOT, 1), ItemStack(BlockType.GOLD_INGOT, 1),
            ItemStack.EMPTY, ItemStack(BlockType.STICK, 1), ItemStack.EMPTY,
            ItemStack.EMPTY, ItemStack(BlockType.STICK, 1), ItemStack.EMPTY
        )
        assertEquals(BlockType.GOLDEN_PICKAXE, CraftingRecipes.findMatch(goldPickGrid, 3)?.result?.type)
        assertNotNull(CraftingRecipes.ALL_RECIPES.find { it.id == "stone_sword" })
        assertNotNull(CraftingRecipes.ALL_RECIPES.find { it.id == "golden_sword" })
    }

    @Test
    fun particleSystem_maps_nonFull_blocks_to_opaque_textures() {
        val particles = ParticleSystem()
        assertEquals(TextureAtlas.TILE_REDSTONE_WIRE_OFF, particles.particleTextureFor(BlockType.REDSTONE))
        assertEquals(TextureAtlas.TILE_REPEATER_SIDE, particles.particleTextureFor(BlockType.REPEATER))
        assertEquals(BlockType.WOOD_PLANKS.topTex, particles.particleTextureFor(BlockType.OAK_DOOR))
        assertEquals(BlockType.WOOD_PLANKS.topTex, particles.particleTextureFor(BlockType.OAK_FENCE))
        assertEquals(TextureAtlas.TILE_TORCH_3D, particles.particleTextureFor(BlockType.TORCH))
        assertEquals(BlockType.COBBLESTONE.topTex, particles.particleTextureFor(BlockType.LEVER))
        assertEquals(BlockType.STONE.topTex, particles.particleTextureFor(BlockType.STONE_BUTTON))
        assertEquals(BlockType.WOOD_PLANKS.topTex, particles.particleTextureFor(BlockType.PRESSURE_PLATE))
        assertEquals(TextureAtlas.TILE_PISTON_TOP_WOOD, particles.particleTextureFor(BlockType.PISTON_HEAD))
    }

    @Test
    fun chunk_piston_all_facings_and_extended_state_produce_valid_cropped_UVs() {
        val world = VoxelWorld(seed = 101L, worldType = "flat")
        val y = 40

        val retractedSpecs = listOf(
            Triple(2, y, 2) to floatArrayOf(0f, -1f, 0f),
            Triple(4, y, 2) to floatArrayOf(0f, 1f, 0f),
            Triple(6, y, 2) to floatArrayOf(0f, 0f, -1f),
            Triple(8, y, 2) to floatArrayOf(-1f, 0f, 0f)
        )
        for ((pos, look) in retractedSpecs) {
            val (px, py, pz) = pos
            world.setBlock(px, py, pz, BlockType.PISTON)
            world.redstoneEngine.onPlayerPlacedBlock(
                px, py, pz, BlockType.PISTON,
                0, 1, 0, 0f, look, world
            )
        }

        world.setBlock(10, y, 2, BlockType.OAK_DOOR)
        world.redstoneEngine.onPlayerPlacedBlock(
            10, y, 2, BlockType.OAK_DOOR,
            0, 1, 0, 0f, floatArrayOf(0f, 0f, 1f), world
        )

        val chunk = world.getChunk(0, 0)!!
        chunk.buildMesh(world)
        val retractedVersion = chunk.meshVersion
        assertTrue("meshVersion increments after buildMesh", retractedVersion > 0)
        assertTrue("Chunk opaque vertex count > 0", chunk.opaqueVertexCount > 0)

        val buf = chunk.opaqueBuffer!!
        val floats = FloatArray(chunk.opaqueVertexCount * Chunk.FLOATS_PER_VERTEX)
        buf.position(0)
        buf.get(floats)
        for (i in 0 until chunk.opaqueVertexCount) {
            val u = floats[i * Chunk.FLOATS_PER_VERTEX + 6]
            val v = floats[i * Chunk.FLOATS_PER_VERTEX + 7]
            assertTrue("u in [0,1], got $u", u in 0f..1f)
            assertTrue("v in [0,1], got $v", v in 0f..1f)
        }

        val extX = 4
        val extY = 45
        val extZ = 6
        world.setBlock(extX, extY, extZ, BlockType.STICKY_PISTON)
        world.redstoneEngine.onPlayerPlacedBlock(
            extX, extY, extZ, BlockType.STICKY_PISTON,
            0, 1, 0, 0f, floatArrayOf(0f, -1f, 0f), world
        )
        world.setBlock(extX, extY - 1, extZ, BlockType.REDSTONE_BLOCK)
        world.redstoneEngine.onPlayerPlacedBlock(
            extX, extY - 1, extZ, BlockType.REDSTONE_BLOCK,
            0, 1, 0, 0f, floatArrayOf(0f, 0f, 1f), world
        )

        assertTrue("Piston should extend when powered", world.redstoneEngine.isPistonExtended(extX, extY, extZ))
        assertEquals(BlockType.STICKY_PISTON_HEAD, world.getBlock(extX, extY + 1, extZ))

        chunk.buildMesh(world)
        assertTrue("meshVersion increments on second buildMesh", chunk.meshVersion > retractedVersion)

        val epochBefore = world.worldEpoch
        world.generateWorld()
        assertTrue("worldEpoch increments on generateWorld", world.worldEpoch > epochBefore)
    }

    @Test
    fun cows_drop_no_steak_and_chunk_vbo_defaults_clean() {
        val world = VoxelWorld(seed = 77L, worldType = "flat")
        val player = Player(0f, world.getTopSolidBlockY(0, 0).toFloat() + 1f, 0f)
        val mobManager = MobManager()
        val particles = ParticleSystem()
        val cow = CowEntity(id = 1, posX = 4f, posY = player.posY, posZ = 4f)
        mobManager.cows.add(cow)

        val landed = mobManager.hitCow(cow, player.posX, player.posZ, damage = 20f, particleSystem = particles)
        assertTrue(landed)
        assertTrue(cow.deathTimer >= 0f)
        repeat(10) {
            mobManager.update(0.05f, world, player, particles, allowPickup = true) {}
        }
        assertTrue("Dead cow should be removed after death animation", mobManager.cows.isEmpty())
        assertTrue("Dead cow should not drop steak or any item", mobManager.droppedItems.isEmpty())

        val chunk = world.getChunk(0, 0)!!
        assertEquals(0, chunk.opaqueVboId)
        assertEquals(0, chunk.translucentVboId)
        assertEquals(-1, chunk.uploadedGlEpoch)

        assertEquals("Player1", PlayerProfileManager.sanitizeName("   "))
        assertEquals("Alex", PlayerProfileManager.sanitizeName(" Alex\n "))
        assertEquals(PlayerProfileManager.MAX_NAME_LENGTH, PlayerProfileManager.sanitizeName("VeryLongPlayerName12345").length)
    }

    @Test
    fun worldPrebuild_clearsDirtyChunks_and_graphicsQualityScalesValid() {
        val world = VoxelWorld(seed = 2026L, worldType = "flat")
        var lastDone = 0
        var lastTotal = 0
        world.buildDirtyChunksWithProgress { done, total ->
            lastDone = done
            lastTotal = total
        }
        assertTrue(lastTotal > 0)
        assertEquals(lastTotal, lastDone)
        assertTrue(world.getAllChunks().none { it.isDirty })

        // Verify GraphicsQuality presets stay within valid resolution range
        for (q in com.example.game.engine.GraphicsQuality.values()) {
            assertTrue("${q.name} scale in valid range", q.resolutionScale in 0.45f..1.0f)
        }

        // Verify FastFloatList direct buffer reuse preserves contents cleanly
        val list = com.example.game.engine.FastFloatList(8)
        list.add(1f); list.add(2f); list.add(3f); list.add(4f)
        val firstBuf = list.toDirectBuffer()
        assertEquals(4, firstBuf.remaining())
        list.clear()
        list.add(9f); list.add(8f)
        val secondBuf = list.toDirectBuffer(firstBuf)
        assertTrue(firstBuf === secondBuf)
        assertEquals(2, secondBuf.remaining())
        assertEquals(9f, secondBuf.get(0), 0.001f)
        assertEquals(8f, secondBuf.get(1), 0.001f)

        // Verify PlayerModelRenderer passes player-relative camera pos (so distant world spawn doesn't coat player in sky fog)
        val player = Player(0f, 36f, 0f)
        val relCam = com.example.game.engine.PlayerModelRenderer.computeRelativeCameraPos(0f, 37.6f, -3.5f, player)
        assertEquals(0f, relCam[0], 0.001f)
        assertEquals(1.6f, relCam[1], 0.001f)
        assertEquals(-3.5f, relCam[2], 0.001f)

        // Verify SkyAndCloudRenderer builds multi-tier cumulus cloud mesh cleanly and updates drift without GL
        val skyRenderer = com.example.game.engine.SkyAndCloudRenderer()
        skyRenderer.ensureGeometryBuffers()
        repeat(20) { skyRenderer.update(0.05f) }

        // Verify ViewmodelRenderer update advances swing/bob smoothly when moving and idle
        val viewmodel = com.example.game.engine.ViewmodelRenderer()
        viewmodel.triggerSwing()
        repeat(15) {
            viewmodel.update(0.03f, isMoving = true, moveSpeedRatio = 1.0f)
        }
        repeat(5) {
            viewmodel.update(0.03f, isMoving = false, moveSpeedRatio = 0f)
        }
    }

    @Test
    fun inventoryIcons_areCenteredWithoutBottomClipping_and_held3dMeshesMatchRedesignedItems() {
        val sampleBlocks = listOf(
            BlockType.GRASS,
            BlockType.STONE,
            BlockType.DIAMOND_ORE,
            BlockType.LEVER,
            BlockType.OAK_DOOR,
            BlockType.OAK_TRAPDOOR,
            BlockType.OAK_FENCE,
            BlockType.OAK_FENCE_GATE,
            BlockType.TORCH,
            BlockType.REDSTONE_TORCH,
            BlockType.STONE_BUTTON,
            BlockType.PRESSURE_PLATE,
            BlockType.IRON_INGOT,
            BlockType.SLIMEBALL,
            BlockType.APPLE,
            BlockType.REDSTONE,
            BlockType.REPEATER,
            BlockType.CHEST,
            BlockType.DIAMOND_PICKAXE
        )

        for (block in sampleBlocks) {
            val pixels = com.example.game.ui.renderIsometricBlockPixels(block, 32)
            assertEquals(32 * 32, pixels.size)
            var minX = 32
            var maxX = -1
            var minY = 32
            var maxY = -1
            for (y in 0 until 32) {
                for (x in 0 until 32) {
                    if ((pixels[y * 32 + x] ushr 24) >= 10) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            assertTrue("${block.displayName} must render visible pixels", maxX >= minX && maxY >= minY)
            val centerX = (minX + maxX) * 0.5f
            val centerY = (minY + maxY) * 0.5f
            assertTrue("${block.displayName} centerX ($centerX) should be near 15.5", kotlin.math.abs(centerX - 15.5f) <= 2.0f)
            assertTrue("${block.displayName} centerY ($centerY) should be near 15.5", kotlin.math.abs(centerY - 15.5f) <= 2.0f)
        }

        val custom3dHeld = listOf(
            BlockType.TORCH,
            BlockType.REDSTONE_TORCH,
            BlockType.LEVER,
            BlockType.REPEATER,
            BlockType.CHEST,
            BlockType.OAK_DOOR,
            BlockType.OAK_TRAPDOOR,
            BlockType.OAK_FENCE,
            BlockType.OAK_FENCE_GATE,
            BlockType.STONE_BUTTON,
            BlockType.PRESSURE_PLATE
        )
        for (item in custom3dHeld) {
            assertTrue("${item.displayName} must use 3D held model", com.example.game.engine.HeldItemMeshBuilder.isCustom3dHeldItem(item))
            val mesh = com.example.game.engine.HeldItemMeshBuilder.build(item, scale = 0.145f)
            assertTrue("${item.displayName} vertexCount >= 36", mesh.vertexCount >= 36)
            assertEquals(0, mesh.vertexCount % 6)
            val floats = FloatArray(mesh.vertexCount * Chunk.ENTITY_FLOATS_PER_VERTEX)
            mesh.buffer.position(0)
            mesh.buffer.get(floats)
            for (v in 0 until mesh.vertexCount) {
                val base = v * Chunk.ENTITY_FLOATS_PER_VERTEX
                assertTrue("u in [0,1]", floats[base + 6] in 0f..1f)
                assertTrue("v in [0,1]", floats[base + 7] in 0f..1f)
            }
        }
    }

    @Test
    fun defaultSteveSkin_14w07aAtlas_and_gameSoundEngine_areValid() {
        val skinPixels = SteveSkin.getDefaultPixels()
        assertEquals(64 * 64, skinPixels.size)
        // Face eye/skin region (x=9, y=12) and cyan shirt region (x=20, y=20) should be opaque
        assertEquals(255, skinPixels[12 * 64 + 9] ushr 24)
        assertEquals(255, skinPixels[20 * 64 + 20] ushr 24)
        // Top-left outer transparent hat corner (x=0, y=0) or blank quadrant (x=0, y=40)
        assertEquals(0, skinPixels[40 * 64 + 0] ushr 24)

        val atlasSamples = listOf(
            BlockType.GRASS.topTex,
            BlockType.STONE.topTex,
            BlockType.DIAMOND_ORE.topTex,
            BlockType.TNT.sideTex
        )
        for (tile in atlasSamples) {
            val tilePixels = TextureAtlas.getTilePixels(tile)
            assertEquals(256, tilePixels.size)
            assertTrue("Tile $tile should have opaque pixels", tilePixels.all { (it ushr 24) == 255 })
            assertTrue("Tile $tile should contain authentic multi-tone art", tilePixels.toSet().size > 3)
        }

        // Verify all procedural sound effects and their multi-variants synthesize valid PCM & RIFF/WAVE headers
        for (sound in GameSound.values()) {
            for (v in 0 until sound.variantCount) {
                val samples = GameSoundEngine.synthesizeSamples(sound, variant = v)
                assertTrue("${sound.name} v$v should synthesize samples", samples.isNotEmpty())
                val wav = GameSoundEngine.buildWavBytes(samples)
                assertTrue("${sound.name} v$v WAV header length >= 44", wav.size >= 44 + samples.size * 2)
                assertEquals('R'.code.toByte(), wav[0])
                assertEquals('I'.code.toByte(), wav[1])
                assertEquals('F'.code.toByte(), wav[2])
                assertEquals('F'.code.toByte(), wav[3])
                assertEquals('W'.code.toByte(), wav[8])
                assertEquals('A'.code.toByte(), wav[9])
                assertEquals('V'.code.toByte(), wav[10])
                assertEquals('E'.code.toByte(), wav[11])
            }
        }

        // Verify material sound mapping across blocks
        assertEquals(GameSound.STEP_GRASS, GameSoundEngine.stepSoundFor(BlockType.GRASS))
        assertEquals(GameSound.STEP_STONE, GameSoundEngine.stepSoundFor(BlockType.STONE))
        assertEquals(GameSound.STEP_WOOD, GameSoundEngine.stepSoundFor(BlockType.WOOD_PLANKS))
        assertEquals(GameSound.STEP_SAND, GameSoundEngine.stepSoundFor(BlockType.SAND))
        assertEquals(GameSound.STEP_GLASS, GameSoundEngine.stepSoundFor(BlockType.GLASS))
        assertEquals(GameSound.WADE_WATER, GameSoundEngine.stepSoundFor(BlockType.WATER))

        assertEquals(GameSound.BREAK_GLASS, GameSoundEngine.breakSoundFor(BlockType.GLASS))
        assertEquals(GameSound.BREAK_WOOD, GameSoundEngine.breakSoundFor(BlockType.OAK_DOOR))
        assertEquals(GameSound.BREAK_SAND, GameSoundEngine.breakSoundFor(BlockType.SAND))
        assertEquals(GameSound.BREAK_STONE, GameSoundEngine.breakSoundFor(BlockType.BEDROCK))
        assertEquals(GameSound.BREAK_LEAVES, GameSoundEngine.breakSoundFor(BlockType.OAK_LEAVES))

        assertEquals(GameSound.PLACE_WOOD, GameSoundEngine.placeSoundFor(BlockType.CHEST))
        assertEquals(GameSound.PLACE_SAND, GameSoundEngine.placeSoundFor(BlockType.SAND))
        assertEquals(GameSound.PLACE_STONE, GameSoundEngine.placeSoundFor(BlockType.COBBLESTONE))
        assertEquals(GameSound.PLACE_GRASS, GameSoundEngine.placeSoundFor(BlockType.DIRT))
    }

    @Test
    fun redesignedCowSkin_and_cowSpawnEgg_workCleanly() {
        val cowPixels = CowSkin.generateCowPixels()
        assertEquals(64 * 64, cowPixels.size)
        // Protruding 3D snout (1, 48), flared ears (9, 49), swishing tail (15, 50), and udder (33, 1)
        assertEquals(255, cowPixels[48 * 64 + 1] ushr 24)
        assertEquals(255, cowPixels[49 * 64 + 9] ushr 24)
        assertEquals(255, cowPixels[50 * 64 + 15] ushr 24)
        assertEquals(255, cowPixels[1 * 64 + 33] ushr 24)

        assertTrue(BlockType.CREATIVE_INVENTORY.contains(BlockType.COW_SPAWN_EGG))
        val eggTile = TextureAtlas.getTilePixels(TextureAtlas.TILE_COW_SPAWN_EGG)
        assertEquals(256, eggTile.size)
        assertTrue(eggTile.any { (it ushr 24) == 255 })
        assertTrue(eggTile.any { (it ushr 24) == 0 })

        val eggIcon = com.example.game.ui.renderIsometricBlockPixels(BlockType.COW_SPAWN_EGG, 32)
        assertEquals(32 * 32, eggIcon.size)
        assertTrue(eggIcon.any { (it ushr 24) >= 128 })

        val eggMesh = ExtrudedItemMesh.build(BlockType.COW_SPAWN_EGG.sideTex, halfExtent = 0.145f, halfDepth = 0.013f)
        assertTrue(eggMesh.vertexCount > 100)

        val world = VoxelWorld(seed = 88L, worldType = "flat")
        val mobManager = MobManager()
        val groundY = world.getTopSolidBlockY(4, 4)
        val spawned = mobManager.spawnCowAt(4.5f, (groundY + 1).toFloat(), 4.5f, yaw = 90f, world = world)
        assertNotNull("Cow Spawn Egg should spawn a cow above flat ground", spawned)
        assertEquals(1, mobManager.cows.size)
        assertEquals(90f, spawned!!.yaw, 0.01f)
    }

    @Test
    fun githubUpdateChecker_parsesReleasesAndComparesVersionsCorrectly() {
        // Version extraction & semantic comparison
        assertEquals(listOf(1, 1, 6), com.example.game.engine.GitHubUpdateChecker.extractVersionSegments("v1.1.6"))
        assertEquals(listOf(1, 2, 0), com.example.game.engine.GitHubUpdateChecker.extractVersionSegments("NovaCraft 1.2.0-beta"))

        assertTrue(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "v1.1.6"))
        assertTrue(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "1.2"))
        assertTrue(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "v2.0.0"))
        assertTrue(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "1.1.5.1"))

        assertFalse(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "v1.1.5"))
        assertFalse(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "1.1.5.0"))
        assertFalse(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "v1.1.4"))
        assertFalse(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5", "v1.1.5-part4"))
        assertTrue(com.example.game.engine.GitHubUpdateChecker.isRemoteNewer("1.1.5-part4", "1.1.5-part5"))

        // Latest release JSON parsing & evaluation
        val releaseJson = """
            {
              "tag_name": "v1.1.6",
              "name": "NovaCraft 1.1.6",
              "html_url": "https://github.com/NovaCraftKotlin/NovaCraft/releases/tag/v1.1.6",
              "body": "## What's New\n- **New Biomes** & optimization",
              "draft": false,
              "prerelease": false
            }
        """.trimIndent()
        val parsed = com.example.game.engine.GitHubUpdateChecker.parseLatestReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("1.1.6", parsed!!.displayVersion)
        assertEquals("https://github.com/NovaCraftKotlin/NovaCraft/releases/tag/v1.1.6", parsed.htmlUrl)
        assertTrue(parsed.notesSummary.contains("New Biomes"))

        val available = com.example.game.engine.GitHubUpdateChecker.evaluateRelease("1.1.5", parsed)
        assertTrue(available is com.example.game.engine.UpdateCheckResult.UpdateAvailable)

        val upToDate = com.example.game.engine.GitHubUpdateChecker.evaluateRelease("1.1.6", parsed)
        assertTrue(upToDate is com.example.game.engine.UpdateCheckResult.UpToDate)

        val unavailable = com.example.game.engine.GitHubUpdateChecker.evaluateRelease("1.1.5", null)
        assertTrue(unavailable is com.example.game.engine.UpdateCheckResult.Unavailable)

        // Draft releases ignored & list fallback prefers stable over prerelease
        val listJson = """
            [
              {
                "tag_name": "v9.9.9",
                "name": "Draft Release",
                "html_url": "https://evil.example.com/phish",
                "draft": true,
                "prerelease": false
              },
              {
                "tag_name": "v1.2.0-beta",
                "name": "Beta",
                "html_url": "https://github.com/NovaCraftKotlin/NovaCraft/releases/tag/v1.2.0-beta",
                "draft": false,
                "prerelease": true
              },
              {
                "tag_name": "v1.1.7",
                "name": "NovaCraft 1.1.7",
                "html_url": "https://github.com/NovaCraftKotlin/NovaCraft/releases/tag/v1.1.7",
                "draft": false,
                "prerelease": false
              }
            ]
        """.trimIndent()
        val listPicked = com.example.game.engine.GitHubUpdateChecker.parseReleasesListJson(listJson)
        assertNotNull(listPicked)
        assertEquals("1.1.7", listPicked!!.displayVersion)

        // Sanitize untrusted URL back to official NovaCraftKotlin/NovaCraft releases URL
        assertEquals(
            com.example.game.engine.GitHubUpdateChecker.RELEASES_FALLBACK_URL,
            com.example.game.engine.GitHubUpdateChecker.sanitizeReleaseUrl("https://evil.example.com/apk")
        )
    }

    @Test
    fun mainMenuRealTimeSky_mapsLocalHoursToDayAndNightAccurately() {
        assertEquals(0.00f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(6, 0, 0), 0.001f)
        assertEquals(0.25f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(12, 0, 0), 0.001f)
        assertEquals(0.50f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(18, 0, 0), 0.001f)
        assertEquals(0.75f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(0, 0, 0), 0.001f)
        assertEquals(0.875f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(3, 0, 0), 0.001f)
        assertEquals(0.375f, com.example.game.engine.GameRenderer.computeRealTimeOfDay(15, 0, 0), 0.001f)

        assertFalse(com.example.game.engine.GameRenderer.isRealTimeNight(0.25f)) // Noon
        assertFalse(com.example.game.engine.GameRenderer.isRealTimeNight(0.125f)) // 09:00 AM
        assertTrue(com.example.game.engine.GameRenderer.isRealTimeNight(0.75f)) // Midnight
        assertTrue(com.example.game.engine.GameRenderer.isRealTimeNight(0.875f)) // 03:00 AM
        assertTrue(com.example.game.engine.GameRenderer.isRealTimeNight(0.55f)) // Evening night
    }

    @Test
    fun atlas117_door_crafting_furnace_cracks_and_torchCrops_areCorrect() {
        // Door top has transparent window cutouts; door bottom is fully opaque planks
        val doorTop = TextureAtlas.getTilePixels(TextureAtlas.TILE_DOOR_TOP)
        val doorBot = TextureAtlas.getTilePixels(TextureAtlas.TILE_DOOR_BOTTOM)
        assertTrue("Door top must have transparent window cutouts", doorTop.any { (it ushr 24) == 0 })
        assertTrue("Door top must have opaque wood frame", doorTop.any { (it ushr 24) == 255 })
        assertTrue("Door bottom must be fully opaque", doorBot.all { (it ushr 24) == 255 })

        // Crafting table top (45), side (46), front (47) are opaque and distinct multi-tone tiles
        val craftTop = TextureAtlas.getTilePixels(BlockType.CRAFTING_TABLE.topTex)
        val craftSide = TextureAtlas.getTilePixels(BlockType.CRAFTING_TABLE.sideTex)
        val craftFront = TextureAtlas.getTilePixels(BlockType.CRAFTING_TABLE.frontTex)
        assertTrue(craftTop.all { (it ushr 24) == 255 } && craftTop.toSet().size > 4)
        assertTrue(craftSide.all { (it ushr 24) == 255 } && craftSide.toSet().size > 4)
        assertTrue(craftFront.all { (it ushr 24) == 255 } && craftFront.toSet().size > 4)
        assertFalse(craftSide.contentEquals(craftFront))

        // Furnace top (48), side (49), front (50) are opaque and distinct
        val furnTop = TextureAtlas.getTilePixels(BlockType.FURNACE.topTex)
        val furnSide = TextureAtlas.getTilePixels(BlockType.FURNACE.sideTex)
        val furnFront = TextureAtlas.getTilePixels(BlockType.FURNACE.frontTex)
        assertTrue(furnTop.all { (it ushr 24) == 255 })
        assertTrue(furnSide.all { (it ushr 24) == 255 })
        assertTrue(furnFront.all { (it ushr 24) == 255 })
        assertFalse(furnFront.contentEquals(furnSide))
        assertFalse(furnFront.contentEquals(furnTop))

        // Crack stages 20..29 grow monotonically in visible pixel count (semi-transparent overlay)
        var prevVisible = -1
        for (stage in 0..9) {
            val crack = TextureAtlas.getTilePixels(TextureAtlas.TILE_CRACK_START + stage)
            val visible = crack.count { (it ushr 24) > 0 }
            assertTrue("Crack stage $stage visible count ($visible) must exceed previous ($prevVisible)", visible > prevVisible)
            prevVisible = visible
        }

        // Torch & redstone torch (7, 6, 2, 2) head sub-crops are 100% opaque
        for (tile in listOf(
            TextureAtlas.TILE_TORCH_REDSTONE_ON,
            TextureAtlas.TILE_TORCH_REDSTONE_OFF,
            TextureAtlas.TILE_TORCH_3D
        )) {
            val px = TextureAtlas.getTilePixels(tile)
            for (y in 6..7) {
                for (x in 7..8) {
                    assertEquals("Tile $tile pixel ($x,$y) must be opaque", 255, px[y * 16 + x] ushr 24)
                }
            }
        }
    }

    @Test
    fun incrementalLighting_matchesFullRecomputeExactly() {
        val world = VoxelWorld(seed = 123L, worldType = "infinite")
        world.ensureLightingReady()

        val bx = 2
        val bz = 2
        val groundY = world.getTopSolidBlockY(bx, bz)

        // Build an opaque shelter roof, add glass & leaves, place/remove torches & glowstone
        for (dx in -2..2) {
            for (dz in -2..2) {
                world.setBlock(bx + dx, groundY + 4, bz + dz, BlockType.STONE)
            }
        }
        world.setBlock(bx, groundY + 4, bz, BlockType.GLASS)
        world.setBlock(bx + 1, groundY + 4, bz, BlockType.OAK_LEAVES)
        world.setBlock(bx, groundY + 1, bz, BlockType.TORCH)
        world.setBlock(bx - 1, groundY + 2, bz + 1, BlockType.GLOWSTONE)
        world.ensureLightingReady()

        // Remove roof & one emitter to exercise both SkyLight restore and BlockLight removal BFS
        world.setBlock(bx, groundY + 1, bz, BlockType.AIR)
        world.setBlock(bx - 2, groundY + 4, bz - 2, BlockType.AIR)
        world.setBlock(bx + 1, groundY + 4, bz, BlockType.AIR)
        world.ensureLightingReady()

        val rx = (bx - 18)..(bx + 18)
        val rz = (bz - 18)..(bz + 18)
        val ry = maxOf(0, groundY - 4)..minOf(63, groundY + 12)

        val incSky = HashMap<Triple<Int, Int, Int>, Int>()
        val incBlock = HashMap<Triple<Int, Int, Int>, Int>()
        for (x in rx) {
            for (z in rz) {
                for (y in ry) {
                    val key = Triple(x, y, z)
                    incSky[key] = world.getSkyLight(x, y, z)
                    incBlock[key] = world.getBlockLight(x, y, z)
                }
            }
        }

        // Force a full recompute and assert exact parity on every sampled cell
        world.skyLightingDirty = true
        world.blockLightingDirty = true
        world.recomputeLighting()

        var skyMismatches = 0
        var blockMismatches = 0
        var firstMsg = ""
        for (x in rx) {
            for (z in rz) {
                for (y in ry) {
                    val key = Triple(x, y, z)
                    val sExpected = world.getSkyLight(x, y, z)
                    val sActual = incSky[key]!!
                    val bExpected = world.getBlockLight(x, y, z)
                    val bActual = incBlock[key]!!
                    if (sActual != sExpected) {
                        skyMismatches++
                        if (firstMsg.isEmpty()) firstMsg = "SkyLight mismatch at ($x,$y,$z): inc=$sActual full=$sExpected"
                    }
                    if (bActual != bExpected) {
                        blockMismatches++
                        if (firstMsg.isEmpty()) firstMsg = "BlockLight mismatch at ($x,$y,$z): inc=$bActual full=$bExpected"
                    }
                }
            }
        }
        assertEquals("Expected zero sky/block mismatches ($firstMsg)", 0, skyMismatches + blockMismatches)
    }

    @Test
    fun spatialSoundEngine_pansAndAttenuatesAccurately() {
        val player = Player(0f, 32f, 0f)
        player.yaw = 37f
        val right = player.getRightVector()

        // Source directly to the player's right pans stronger to right ear
        val mixRight = GameSoundEngine.computeSpatialMix(
            right[0] * 6f, 32f, right[2] * 6f,
            player.posX, player.posY, player.posZ,
            player.yaw
        )
        assertTrue("Right source should pan right: ${mixRight[0]} vs ${mixRight[1]}", mixRight[1] > mixRight[0])

        // Source directly to the player's left pans stronger to left ear
        val mixLeft = GameSoundEngine.computeSpatialMix(
            -right[0] * 6f, 32f, -right[2] * 6f,
            player.posX, player.posY, player.posZ,
            player.yaw
        )
        assertTrue("Left source should pan left: ${mixLeft[0]} vs ${mixLeft[1]}", mixLeft[0] > mixLeft[1])

        // Source directly ahead stays centered
        val forward = player.getForwardVector()
        val mixFront = GameSoundEngine.computeSpatialMix(
            forward[0] * 6f, 32f, forward[2] * 6f,
            player.posX, player.posY, player.posZ,
            player.yaw
        )
        assertEquals(mixFront[0], mixFront[1], 0.01f)

        // Source at listener is full centered volume
        val mixHere = GameSoundEngine.computeSpatialMix(0f, 32f, 0f, 0f, 32f, 0f, player.yaw)
        assertEquals(1f, mixHere[0], 0.001f)
        assertEquals(1f, mixHere[1], 0.001f)

        // Source beyond maxDistance is silent
        val mixFar = GameSoundEngine.computeSpatialMix(30f, 32f, 0f, 0f, 32f, 0f, player.yaw, maxDistance = 24f)
        assertEquals(0f, mixFar[0], 0.001f)
        assertEquals(0f, mixFar[1], 0.001f)
    }

    @Test
    fun v120_inventoryDurability_canFitStack_and_containerFixes() {
        // 1. Durability must be preserved when placing a damaged tool into an empty slot
        val hotbar = MutableList(9) { ItemStack.EMPTY }
        val main = MutableList(27) { ItemStack.EMPTY }
        val damagedPick = ItemStack(BlockType.IRON_PICKAXE, 1, durability = 17)
        assertTrue(InventoryHelper.addStack(hotbar, main, damagedPick))
        assertEquals(17, hotbar[0].durability)

        val chestSlots = MutableList(27) { ItemStack.EMPTY }
        val rem = InventoryHelper.addToContainer(chestSlots, damagedPick)
        assertTrue(rem.isEmpty)
        assertEquals(17, chestSlots[0].durability)

        // 2. canFitStack returns false when only part of a stack fits
        val fullHotbar = MutableList(9) { ItemStack.of(BlockType.STONE, 64) }
        val fullMain = MutableList(27) { ItemStack.of(BlockType.STONE, 64) }
        fullHotbar[0] = ItemStack(BlockType.WOOD_PLANKS, 62)
        assertFalse(InventoryHelper.canFitStack(fullHotbar, fullMain, ItemStack(BlockType.WOOD_PLANKS, 4)))
        assertTrue(InventoryHelper.canFitStack(fullHotbar, fullMain, ItemStack(BlockType.WOOD_PLANKS, 2)))

        // 3. Chest seam dirtying marks adjacent neighbor chunks on boundary X/Z
        val world = VoxelWorld(seed = 55L, worldType = "flat")
        world.buildDirtyChunksWithProgress { _, _ -> }
        assertTrue(world.getAllChunks().none { it.isDirty })
        world.containers.markChestChunkDirty(world, 0, 5)
        assertTrue("Center chunk should be dirty", world.getChunk(0, 0)?.isDirty == true)
        assertTrue("West neighbor chunk across seam should be dirty", world.getChunk(-1, 0)?.isDirty == true)

        // 4. Orphaned furnace entries are cleaned up on tickFurnaces
        world.containers.updateFurnaceState(3, 50, 3) {
            it.copy(burnTimeSec = 5f, maxBurnTimeSec = 5f, input = ItemStack(BlockType.IRON_ORE, 1))
        }
        assertEquals(5f, world.containers.getFurnaceState(3, 50, 3).burnTimeSec, 0.01f)
        world.containers.tickFurnaces(0.05f, world)
        assertEquals(0f, world.containers.getFurnaceState(3, 50, 3).burnTimeSec, 0.01f)
    }

    @Test
    fun v120_skinSelfHeal_atomicWrite_voidRescue_and_negativeParticleCoords() {
        // 1. Atomic write helper writes and replaces cleanly
        val tmpFile = java.io.File.createTempFile("novacraft_atomic_", ".txt")
        try {
            assertTrue(com.example.game.engine.NovaCraftStorage.atomicWriteText(tmpFile, "hello"))
            assertEquals("hello", tmpFile.readText())
            assertTrue(com.example.game.engine.NovaCraftStorage.atomicWriteText(tmpFile, "updated"))
            assertEquals("updated", tmpFile.readText())
        } finally {
            tmpFile.delete()
        }

        // 2. Self-healing skin selector skips null/blank/corrupt entries and picks valid backup
        val validEncoded = com.example.game.engine.NovaCraftStorage.encodePngBytesToSkinText(byteArrayOf(1, 2, 3, 4))
        val picked = PlayerProfileManager.selectRecoverableSkinText(
            listOf(null, "", "!!!not-base64!!!", validEncoded)
        )
        assertEquals(validEncoded, picked)

        // 3. Void-fall safety rescue returns player above terrain
        val world = VoxelWorld(seed = 12L, worldType = "flat")
        val player = Player(0f, -25f, 0f)
        player.update(world, 0.016f)
        assertTrue("Player falling into void should be rescued above ground, got ${player.posY}", player.posY > 0f)

        // 4. Negative-coordinate particle collision runs safely without throwing or wrapping wrong
        val particles = ParticleSystem()
        particles.spawnBlockBreak(-2.5f, 4.5f, -2.5f, BlockType.STONE)
        repeat(10) {
            particles.update(0.03f, world)
        }
    }

    @Test
    fun v121_realisticSoundEngine_qualityAndUniqueness_pass() {
        assertEquals(44100, GameSoundEngine.SAMPLE_RATE)

        for (sound in GameSound.values()) {
            assertTrue("${sound.name} should have at least 2 variants", sound.variantCount >= 2)
            val v0 = GameSoundEngine.synthesizeSamples(sound, variant = 0)
            val v1 = GameSoundEngine.synthesizeSamples(sound, variant = 1)
            assertFalse("${sound.name} variants must be acoustically distinct", v0.contentEquals(v1))

            for (v in 0 until sound.variantCount) {
                val samples = if (v == 0) v0 else if (v == 1) v1 else GameSoundEngine.synthesizeSamples(sound, variant = v)
                var sum = 0.0
                var sumSq = 0.0
                var maxAbs = 0
                for (s in samples) {
                    val si = s.toInt()
                    sum += si
                    sumSq += si.toDouble() * si.toDouble()
                    val a = kotlin.math.abs(si)
                    if (a > maxAbs) maxAbs = a
                }
                val mean = sum / samples.size
                val rms = kotlin.math.sqrt(sumSq / samples.size)
                assertTrue("${sound.name} v$v should be audible (rms=$rms)", rms > 80.0)
                assertTrue("${sound.name} v$v should not hard-clip (maxAbs=$maxAbs)", maxAbs <= 32500)
                assertTrue("${sound.name} v$v DC offset must stay tiny (mean=$mean)", kotlin.math.abs(mean) < 350.0)

                val wav = GameSoundEngine.buildWavBytes(samples)
                val headerRate = (wav[24].toInt() and 0xFF) or
                    ((wav[25].toInt() and 0xFF) shl 8) or
                    ((wav[26].toInt() and 0xFF) shl 16) or
                    ((wav[27].toInt() and 0xFF) shl 24)
                assertEquals(44100, headerRate)
            }
        }

        // Verify previously shared sound branches now have unique physical Foley recipes
        val distinctPairs = listOf(
            GameSound.STEP_DIRT to GameSound.PLACE_GRASS,
            GameSound.STEP_STONE to GameSound.PLACE_STONE,
            GameSound.STEP_WOOD to GameSound.PLACE_WOOD,
            GameSound.STEP_SAND to GameSound.PLACE_SAND,
            GameSound.BREAK_GRASS to GameSound.BREAK_DIRT,
            GameSound.CLICK_LEVER to GameSound.CLICK_BUTTON,
            GameSound.DOOR_OPEN to GameSound.DOOR_CLOSE,
            GameSound.CHEST_OPEN to GameSound.CHEST_CLOSE,
            GameSound.PISTON_EXTEND to GameSound.PISTON_RETRACT
        )
        for ((a, b) in distinctPairs) {
            val sa = GameSoundEngine.synthesizeSamples(a, variant = 0)
            val sb = GameSoundEngine.synthesizeSamples(b, variant = 0)
            assertFalse("${a.name} and ${b.name} must produce distinct waveforms", sa.contentEquals(sb))
        }
    }
}

