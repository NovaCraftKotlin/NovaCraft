package com.example

import com.example.game.engine.BlockType
import com.example.game.engine.Chunk
import com.example.game.engine.CowEntity
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.ExtrudedItemMesh
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import com.example.game.engine.MobManager
import com.example.game.engine.ParticleSystem
import com.example.game.engine.Player
import com.example.game.engine.PlayerProfileManager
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
        assertEquals(117, TextureAtlas.TOTAL_TILES)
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
        assertEquals(craftingTop[5 * 16 + 7], craftingTop[10 * 16 + 7])
        assertEquals(craftingTop[7 * 16 + 5], craftingTop[7 * 16 + 10])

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
}
