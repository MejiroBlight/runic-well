package mejiroblight.runicwell

import mejiroblight.runicwell.shadow.ShadowBanishingLanternItem
import mejiroblight.runicwell.well.RunicWellStructure
import mejiroblight.runicwell.well.WellSavedData
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderSet
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.Mth
import net.minecraft.world.entity.MobSpawnType
import net.minecraft.world.InteractionResult
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.LevelHeightAccessor
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.levelgen.GenerationStep
import net.minecraft.world.level.levelgen.VerticalAnchor
import net.minecraft.world.level.levelgen.FlatLevelSource
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings
import net.minecraft.world.level.levelgen.structure.BoundingBox
import net.minecraft.world.level.levelgen.structure.Structure
import net.minecraft.world.level.levelgen.structure.StructureStart
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings
import net.minecraft.world.level.WorldGenLevel
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.portal.DimensionTransition
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.RegisterCommandsEvent
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.tick.PlayerTickEvent
import java.util.Optional
import java.lang.reflect.Proxy
import java.util.function.Predicate

object WellBottomDimension {
    private const val FUEL_INTERVAL_TICKS = 20
    private const val MIN_WORLD_Y = 0
    private const val MAX_WORLD_Y = 127
    private const val CAVE_MIN_Y = 100
    private const val CAVE_HALF_WIDTH = 25
    private const val CAVE_HEIGHT = 25
    private const val CAVE_CENTER_Y = 112.0
    private const val CAVE_RADIUS_Y = 14.0
    private const val CAVE_NOISE_SEED = 0x57454C4C424F5454L
    private const val WATER_SURFACE_Y = CAVE_MIN_Y + CAVE_HEIGHT / 3
    private const val VILLAGE_JIGSAW_DEPTH = 6
    private const val VILLAGE_JIGSAW_RADIUS = 32
    private const val ROOM_RESET_RADIUS = VILLAGE_JIGSAW_RADIUS + 32
    private const val VILLAGE_GENERATION_SEED = 40L
    private val arrival = Vec3(0.5, WATER_SURFACE_Y + 1.0, 0.5)
    fun register() {
        NeoForge.EVENT_BUS.addListener(::onPortalClick)
        NeoForge.EVENT_BUS.addListener(::onPlayerTick)
        NeoForge.EVENT_BUS.addListener(::registerCommands)
        NeoForge.EVENT_BUS.addListener(::onMobSpawnPositionCheck)
    }

    fun registerCommands(event: RegisterCommandsEvent) {
        event.dispatcher.register(
            Commands.literal("runicwell")
                .then(
                    Commands.literal("well_bottom")
                        .then(
                            Commands.literal("initialize")
                                .requires { it.hasPermission(2) }
                                .executes { context -> initializeFromCommand(context.source) }
                        )
                )
        )
    }

    private fun onPortalClick(event: PlayerInteractEvent.RightClickBlock) {
        if (!event.itemStack.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) ||
            !event.level.getBlockState(event.pos).`is`(Blocks.BARRIER)
        ) return

        event.cancellationResult = InteractionResult.SUCCESS
        event.isCanceled = true
        val level = event.level as? ServerLevel ?: return
        val isFourthLayerCenter = WellSavedData.get(level).all().any { well ->
            val center = RunicWellStructure.fourthLayerCenter(well.candidate)
            center == event.pos && level.getBlockState(center).`is`(Blocks.BARRIER)
        }
        if (!isFourthLayerCenter) return

        val player = event.entity as? ServerPlayer ?: return
        val target = player.server.getLevel(RunicWell.WELL_BOTTOM_DIMENSION)
        if (target == null) {
            RunicWell.LOGGER.error("Well Bottom dimension is not available on this server")
            player.displayClientMessage(Component.translatable("message.runicwell.dimension_unavailable"), true)
            return
        }

        ensureCave(target)
        player.changeDimension(
            DimensionTransition(
                target,
                arrival,
                Vec3.ZERO,
                player.yRot,
                player.xRot,
                DimensionTransition.DO_NOTHING
            )
        )
    }

    private fun onPlayerTick(event: PlayerTickEvent.Post) {
        val player = event.entity as? ServerPlayer ?: return
        val level = player.serverLevel()
        if (level.dimension() != RunicWell.WELL_BOTTOM_DIMENSION) return

        ensureCave(level)
        if (player.y < MIN_WORLD_Y || player.y >= MAX_WORLD_Y + 1.0) {
            player.hurt(player.damageSources().fellOutOfWorld(), VOID_DAMAGE)
        }

        val lanterns = player.inventory.items + player.inventory.offhand
        if (player.tickCount % FUEL_INTERVAL_TICKS == 0) {
            lanterns.firstOrNull {
                it.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) &&
                    ShadowBanishingLanternItem.light(it) > 0
            }?.let {
                ShadowBanishingLanternItem.removeLight(it, 1)
                player.inventory.setChanged()
            }
        }

        val hasFuel = lanterns.any {
            it.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) &&
                ShadowBanishingLanternItem.light(it) > 0
        }
        if (!hasFuel) {
            if (player.getEffect(MobEffects.BLINDNESS)?.duration?.let { it > 40 } != true) {
                player.addEffect(MobEffectInstance(MobEffects.BLINDNESS, 60, 0, true, true))
            }
            if (player.getEffect(MobEffects.WITHER)?.let { it.amplifier >= 1 && it.duration > 40 } != true) {
                player.addEffect(MobEffectInstance(MobEffects.WITHER, 60, 1, true, true))
            }
        }
    }

    private fun onMobSpawnPositionCheck(event: MobSpawnEvent.PositionCheck) {
        if (event.level.level.dimension() == RunicWell.WELL_BOTTOM_DIMENSION &&
            event.spawnType == MobSpawnType.NATURAL
        ) {
            event.result = MobSpawnEvent.PositionCheck.Result.FAIL
        }
    }

    private fun ensureCave(level: ServerLevel) {
        val data = WellBottomSavedData.get(level)
        if (data.caveGenerated) return

        generateCave(level)
        data.markCaveGenerated()
    }

    private fun initializeFromCommand(source: CommandSourceStack): Int {
        val level = source.server.getLevel(RunicWell.WELL_BOTTOM_DIMENSION)
        if (level == null) {
            source.sendFailure(Component.literal("Well Bottom dimension is not available."))
            return 0
        }

        resetCaveArea(level)
        generateCave(level)
        WellBottomSavedData.get(level).markCaveGenerated()
        source.sendSuccess(
            { Component.literal("Well Bottom dimension initialized. Generated area was reset; player-built blocks there were removed.") },
            true
        )
        return 1
    }

    private fun resetCaveArea(level: ServerLevel) {
        val minX = -ROOM_RESET_RADIUS
        val maxX = ROOM_RESET_RADIUS
        val minZ = -ROOM_RESET_RADIUS
        val maxZ = ROOM_RESET_RADIUS
        for (chunkX in (minX shr 4)..(maxX shr 4)) {
            for (chunkZ in (minZ shr 4)..(maxZ shr 4)) {
                level.getChunk(chunkX, chunkZ)
            }
        }

        for (x in minX..maxX) {
            for (y in MIN_WORLD_Y..MAX_WORLD_Y) {
                for (z in minZ..maxZ) {
                    val pos = BlockPos(x, y, z)
                    if (!level.getBlockState(pos).`is`(Blocks.BEDROCK)) {
                        level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS)
                    }
                }
            }
        }
    }

    private fun generateCave(level: ServerLevel) {
        val minX = -CAVE_HALF_WIDTH - SHELL_THICKNESS
        val maxX = CAVE_HALF_WIDTH + SHELL_THICKNESS - 1
        val minZ = -CAVE_HALF_WIDTH - SHELL_THICKNESS
        val maxZ = CAVE_HALF_WIDTH + SHELL_THICKNESS - 1
        for (chunkX in (minX shr 4)..(maxX shr 4)) {
            for (chunkZ in (minZ shr 4)..(maxZ shr 4)) {
                level.getChunk(chunkX, chunkZ)
            }
        }

        for (x in minX..maxX) {
            for (y in CAVE_MIN_Y..CAVE_MIN_Y + CAVE_HEIGHT - 1) {
                for (z in minZ..maxZ) {
                    if (isInsideCave(x, y, z)) {
                        val state = if (y < WATER_SURFACE_Y) {
                            RunicWell.MELTING_SHADOW_BLOCK.get()!!.defaultBlockState()
                        } else {
                            Blocks.AIR.defaultBlockState()
                        }
                        level.setBlock(BlockPos(x, y, z), state, Block.UPDATE_CLIENTS)
                    }
                }
            }
        }

        for (x in minX..maxX) {
            for (y in CAVE_MIN_Y - SHELL_THICKNESS..CAVE_MIN_Y + CAVE_HEIGHT + SHELL_THICKNESS - 1) {
                for (z in minZ..maxZ) {
                    if (isInsideCave(x, y, z)) continue
                    if (!isWithinCaveShell(x, y, z)) continue
                    val state = if (isMudPatch(x, y, z)) Blocks.MUD.defaultBlockState()
                    else Blocks.DEEPSLATE.defaultBlockState()
                    level.setBlock(BlockPos(x, y, z), state, Block.UPDATE_CLIENTS)
                }
            }
        }

        generateJigsawVillage(level)
        level.setDefaultSpawnPos(BlockPos(0, WATER_SURFACE_Y + 1, 0), 0.0f)
    }

    private fun isWithinCaveShell(x: Int, y: Int, z: Int): Boolean {
        for (dx in -SHELL_THICKNESS..SHELL_THICKNESS) {
            for (dy in -SHELL_THICKNESS..SHELL_THICKNESS) {
                for (dz in -SHELL_THICKNESS..SHELL_THICKNESS) {
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) + kotlin.math.abs(dz) <= SHELL_THICKNESS &&
                        isInsideCave(x + dx, y + dy, z + dz)
                    ) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun isMudPatch(x: Int, y: Int, z: Int): Boolean =
        y in CAVE_MIN_Y + 2..CAVE_MIN_Y + CAVE_HEIGHT - 3 &&
            caveNoise(x / 4.0, y / 3.0, z / 4.0) > MUD_PATCH_THRESHOLD

    fun generateJigsawVillage(level: ServerLevel) {
        val structureStart = createJigsawVillageStart(level)
        val generator = level.chunkSource.generator
        val caveHeightLevel = caveHeightWorldGenLevel(level)
        val bounds = structureStart.boundingBox
        for (chunkX in (bounds.minX() shr 4)..(bounds.maxX() shr 4)) {
            for (chunkZ in (bounds.minZ() shr 4)..(bounds.maxZ() shr 4)) {
                val chunk = ChunkPos(chunkX, chunkZ)
                val chunkBounds = BoundingBox(
                    chunk.minBlockX,
                    MIN_WORLD_Y,
                    chunk.minBlockZ,
                    chunk.minBlockX + 15,
                    MAX_WORLD_Y,
                    chunk.minBlockZ + 15
                )
                structureStart.placeInChunk(
                    caveHeightLevel,
                    level.structureManager(),
                    generator,
                    level.random,
                    chunkBounds,
                    chunk
                )
            }
        }
        restoreVillageBlocksOutsideCave(level, bounds)
        clearRoadsAboveCave(level)
    }

    fun caveHeightWorldGenLevel(level: ServerLevel): WorldGenLevel =
        Proxy.newProxyInstance(
            WorldGenLevel::class.java.classLoader,
            arrayOf(WorldGenLevel::class.java)
        ) { _, method, args ->
            if (method.name == "getHeight" &&
                args?.size == 3 &&
                args[0] is Heightmap.Types
            ) {
                WATER_SURFACE_Y
            } else {
                method.invoke(level, *(args ?: emptyArray()))
            }
        } as WorldGenLevel

    fun clearRoadsAboveCave(level: ServerLevel) {
        for (x in -ROOM_RESET_RADIUS..ROOM_RESET_RADIUS) {
            for (z in -ROOM_RESET_RADIUS..ROOM_RESET_RADIUS) {
                val pos = BlockPos(x, MAX_WORLD_Y, z)
                if (!level.getBlockState(pos).`is`(Blocks.BEDROCK)) {
                    level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS)
                }
            }
        }
    }

    fun restoreVillageBlocksOutsideCave(level: ServerLevel, bounds: BoundingBox) {
        for (x in bounds.minX()..bounds.maxX()) {
            for (y in bounds.minY()..bounds.maxY()) {
                for (z in bounds.minZ()..bounds.maxZ()) {
                    if (isInsideCave(x, y, z)) continue
                    val pos = BlockPos(x, y, z)
                    val restoredState = when {
                        isWithinCaveShell(x, y, z) && isMudPatch(x, y, z) -> Blocks.MUD.defaultBlockState()
                        isWithinCaveShell(x, y, z) -> Blocks.DEEPSLATE.defaultBlockState()
                        else -> Blocks.BEDROCK.defaultBlockState()
                    }
                    if (level.getBlockState(pos) != restoredState) {
                        level.setBlock(pos, restoredState, Block.UPDATE_CLIENTS)
                    }
                }
            }
        }
    }

    fun createJigsawVillageStart(
        level: ServerLevel,
        generationSeed: Long = VILLAGE_GENERATION_SEED
    ): StructureStart {
        val poolKey = ResourceKey.create(
            Registries.TEMPLATE_POOL,
            ResourceLocation.withDefaultNamespace("village/plains/town_centers")
        )
        val startPool = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).getHolderOrThrow(poolKey)
        val structure = JigsawStructure(
            Structure.StructureSettings(
                HolderSet.direct(),
                emptyMap(),
                GenerationStep.Decoration.SURFACE_STRUCTURES,
                TerrainAdjustment.NONE
            ),
            startPool,
            Optional.empty(),
            VILLAGE_JIGSAW_DEPTH,
            ConstantHeight.of(VerticalAnchor.absolute(WATER_SURFACE_Y)),
            true,
            Optional.empty(),
            VILLAGE_JIGSAW_RADIUS,
            emptyList(),
            DimensionPadding.ZERO,
            LiquidSettings.IGNORE_WATERLOGGING
        )
        val generator = level.chunkSource.generator
        val villageHeightSettings = FlatLevelGeneratorSettings(
            Optional.empty(),
            level.getBiome(BlockPos(0, WATER_SURFACE_Y, 0)),
            emptyList()
        )
        repeat(WATER_SURFACE_Y) {
            villageHeightSettings.layers.add(Blocks.STONE.defaultBlockState())
        }
        val villageGenerator = FlatLevelSource(villageHeightSettings)
        val chunkPos = ChunkPos(0, 0)
        val context = Structure.GenerationContext(
            level.registryAccess(),
            villageGenerator,
            villageGenerator.biomeSource,
            level.chunkSource.randomState(),
            level.getStructureManager(),
            generationSeed,
            chunkPos,
            LevelHeightAccessor.create(MIN_WORLD_Y, MAX_WORLD_Y + 1),
            Predicate { true }
        )
        val generation = structure.findGenerationPoint(context).orElseThrow {
            IllegalStateException("Unable to generate a Well Bottom jigsaw village from $poolKey")
        }
        val structureStart = StructureStart(structure, chunkPos, 0, generation.getPiecesBuilder().build())
        check(structureStart.isValid()) { "Well Bottom jigsaw village generated no structure pieces" }
        check(structureStart.pieces.all {
            it.boundingBox.minY() >= MIN_WORLD_Y && it.boundingBox.maxY() <= MAX_WORLD_Y
        }) {
            "A Well Bottom jigsaw village piece is outside the configured world height"
        }
        return structureStart
    }

    private fun isInsideCave(pos: BlockPos): Boolean = isInsideCave(pos.x, pos.y, pos.z)

    private fun isInsideCave(x: Int, y: Int, z: Int): Boolean {
        if (y !in CAVE_MIN_Y..CAVE_MIN_Y + CAVE_HEIGHT - 1) return false

        val normalizedX = (x + 0.5) / CAVE_HALF_WIDTH
        val normalizedY = ((y + 0.5) - CAVE_CENTER_Y) / CAVE_RADIUS_Y
        val normalizedZ = (z + 0.5) / CAVE_HALF_WIDTH
        val distance = normalizedX * normalizedX + normalizedY * normalizedY + normalizedZ * normalizedZ
        return distance < 1.0 + caveNoise(x / 8.0, y / 5.0, z / 8.0) * CAVE_BOUNDARY_VARIATION
    }

    private fun caveNoise(x: Double, y: Double, z: Double): Double {
        val floorX = Mth.floor(x)
        val floorY = Mth.floor(y)
        val floorZ = Mth.floor(z)
        val blendX = smooth(x - floorX)
        val blendY = smooth(y - floorY)
        val blendZ = smooth(z - floorZ)

        fun noiseAtY(y: Int): Double {
            val atZ0 = lerp(
                blendX,
                latticeNoise(floorX, y, floorZ),
                latticeNoise(floorX + 1, y, floorZ)
            )
            val atZ1 = lerp(
                blendX,
                latticeNoise(floorX, y, floorZ + 1),
                latticeNoise(floorX + 1, y, floorZ + 1)
            )
            return lerp(blendZ, atZ0, atZ1)
        }
        return lerp(blendY, noiseAtY(floorY), noiseAtY(floorY + 1))
    }

    private fun latticeNoise(x: Int, y: Int, z: Int): Double {
        var hash = CAVE_NOISE_SEED
        hash = (hash xor (x.toLong() * -7046029254386353131L)) * -4658895280553007687L
        hash = (hash xor (y.toLong() * -7046029254386353131L)) * -4658895280553007687L
        hash = (hash xor (z.toLong() * -7046029254386353131L)) * -4658895280553007687L
        hash = (hash xor (hash ushr 30)) * -4658895280553007687L
        hash = (hash xor (hash ushr 27)) * -7723592293110705685L
        hash = hash xor (hash ushr 31)
        return (hash ushr 11).toDouble() / MAX_RANDOM_DOUBLE * 2.0 - 1.0
    }

    private fun smooth(value: Double): Double = value * value * (3.0 - 2.0 * value)

    private fun lerp(delta: Double, start: Double, end: Double): Double =
        start + delta * (end - start)

    private const val VOID_DAMAGE = 4.0f
    private const val CAVE_BOUNDARY_VARIATION = 0.16
    private const val MAX_RANDOM_DOUBLE = 9007199254740992.0
    private const val SHELL_THICKNESS = 2
    private const val MUD_PATCH_THRESHOLD = 0.55
}
