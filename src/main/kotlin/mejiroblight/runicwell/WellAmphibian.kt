package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.world.entity.EntityType
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.ai.util.DefaultRandomPos
import net.minecraft.world.entity.animal.axolotl.Axolotl
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.pathfinder.PathType
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import mejiroblight.runicwell.RunicWell
import net.minecraft.world.entity.animal.axolotl.AxolotlAi

class WellAmphibian(type: EntityType<out WellAmphibian>, level: Level) : Axolotl(type, level) {
    var homePosition: BlockPos? = null
        private set

    private var nextHomeSearch = 0
    private var nextWander = 0
    private var openedTrapdoor: BlockPos? = null

    init {
        setPathfindingMalus(PathType.TRAPDOOR, 0.0f)

    }

    override fun isInWater(): Boolean = super.isInWater() || isTouchingShadow()

    override fun isInWaterOrBubble(): Boolean = super.isInWaterOrBubble() || isTouchingShadow()

    override fun mobInteract(player: Player, hand: InteractionHand): InteractionResult {
        if (player.getItemInHand(hand).`is`(Items.BUCKET)) return InteractionResult.PASS
        return super.mobInteract(player, hand)
    }

    override fun canBeAffected(effectInstance: MobEffectInstance): Boolean =
        !effectInstance.`is`(MobEffects.WITHER) &&
            !effectInstance.`is`(MobEffects.BLINDNESS) &&
            super.canBeAffected(effectInstance)

    override fun tick() {
        super.tick()
        (level() as? ServerLevel)?.let(::updateHome)
        val movementSpeed = getAttribute(Attributes.MOVEMENT_SPEED) ?: return
        val hasLandSpeed = movementSpeed.hasModifier(LAND_SPEED_MODIFIER_ID)
        if (!isInWaterOrBubble && !isInLava) {
            if (!hasLandSpeed) movementSpeed.addTransientModifier(LAND_SPEED_MODIFIER)
        } else if (hasLandSpeed) {
            movementSpeed.removeModifier(LAND_SPEED_MODIFIER_ID)
        }
    }

    override fun customServerAiStep() {
        val serverLevel = level() as? ServerLevel ?: return
        super.customServerAiStep()
        openTrapdoorOnPath(serverLevel)

        if (isNight(serverLevel.dayTime)) {
            val home = homePosition ?: return
            val destination = findHomeDestination(home) ?: return
            val target = navigation.targetPos
            if (!navigation.isInProgress || target == null ||
                target.distSqr(destination) > HOME_PATH_REUSE_DISTANCE_SQUARED
            ) {
                navigation.moveTo(destination.x + 0.5, destination.y.toDouble(), destination.z + 0.5, HOME_SPEED)
            }
            nextWander = 0
        } else {
            if (nextWander > 0) nextWander--
            if (!navigation.isInProgress || nextWander == 0) {
                val destination = DefaultRandomPos.getPos(this, WANDER_HORIZONTAL_RANGE, WANDER_VERTICAL_RANGE)
                if (destination != null) {
                    navigation.moveTo(destination.x, destination.y, destination.z, WANDER_SPEED)
                    nextWander = WANDER_INTERVAL + random.nextInt(WANDER_INTERVAL)
                }
            }
        }
    }

    private fun updateHome(serverLevel: ServerLevel) {
        val currentHome = homePosition
        if (currentHome != null &&
            (!serverLevel.getBlockState(currentHome).`is`(RunicWell.MOSS_SEAT.get()) ||
                tickCount % HOME_SEARCH_INTERVAL == 0 && !canReachHome(currentHome))
        ) {
            homePosition = null
        }
        if (homePosition == null && (nextHomeSearch <= 0 || tickCount % HOME_SEARCH_INTERVAL == 0)) {
            homePosition = findHome(serverLevel)
            nextHomeSearch = HOME_SEARCH_INTERVAL
            homePosition?.let { restrictTo(it, HOME_ROAM_RADIUS) } ?: clearRestriction()
        } else nextHomeSearch--
    }

    override fun addAdditionalSaveData(tag: CompoundTag) {
        super.addAdditionalSaveData(tag)
        homePosition?.let { tag.put(HOME_TAG, NbtUtils.writeBlockPos(it)) }
    }

    override fun readAdditionalSaveData(tag: CompoundTag) {
        super.readAdditionalSaveData(tag)
        homePosition = NbtUtils.readBlockPos(tag, HOME_TAG).orElse(null)
        homePosition?.let {
            restrictTo(it, HOME_ROAM_RADIUS)
            nextHomeSearch = HOME_SEARCH_INTERVAL
        }
    }

    private fun findHome(level: ServerLevel): BlockPos? {
        val origin = blockPosition()
        val candidates = buildList {
            for (x in origin.x - HOME_SEARCH_RADIUS..origin.x + HOME_SEARCH_RADIUS) {
                for (y in origin.y - HOME_VERTICAL_SEARCH_RADIUS..origin.y + HOME_VERTICAL_SEARCH_RADIUS) {
                    for (z in origin.z - HOME_SEARCH_RADIUS..origin.z + HOME_SEARCH_RADIUS) {
                        val pos = BlockPos(x, y, z)
                        if (origin.distSqr(pos) <= HOME_SEARCH_RADIUS_SQUARED &&
                            level.hasChunkAt(pos) &&
                            level.getBlockState(pos).`is`(RunicWell.MOSS_SEAT.get())
                        ) {
                            add(pos)
                        }
                    }
                }
            }
        }
        return candidates.sortedBy { it.distSqr(origin) }
            .firstOrNull { isHomeAvailable(level, it) && canReachHome(it) }
    }

    private fun canReachHome(pos: BlockPos): Boolean {
        return findHomeDestination(pos) != null
    }

    private fun findHomeDestination(pos: BlockPos): BlockPos? {
        val destinations = listOf(
            pos.relative(Direction.NORTH),
            pos.relative(Direction.SOUTH),
            pos.relative(Direction.EAST),
            pos.relative(Direction.WEST)
        )
        return destinations.firstOrNull { destination ->
            navigation.createPath(destination, 0)?.canReach() == true
        }
    }

    private fun isHomeAvailable(level: ServerLevel, pos: BlockPos): Boolean {
        val nearbyAmphibians = level.getEntitiesOfClass(
            WellAmphibian::class.java,
            AABB(pos).inflate(HOME_ROAM_RADIUS + 1.0)
        )
        return nearbyAmphibians.none { it !== this && it.isAlive && it.homePosition == pos }
    }

    private fun openTrapdoorOnPath(level: ServerLevel) {
        val path = navigation.path
        var target: BlockPos? = null
        if (path != null) {
            val start = path.nextNodeIndex
            val end = minOf(path.nodeCount, start + TRAPDOOR_LOOKAHEAD)
            for (index in start until end) {
                val pos = path.getNodePos(index)
                val state = level.getBlockState(pos)
                if (state.block is TrapDoorBlock && !state.getValue(BlockStateProperties.OPEN)) {
                    target = pos
                    break
                }
            }
        }

        val currentDoor = openedTrapdoor
        if (currentDoor != null && currentDoor != target &&
            boundingBox.inflate(TRAPDOOR_CLOSE_DISTANCE).contains(currentDoor.center)
        ) {
            target = currentDoor
        }
        if (currentDoor != null && currentDoor != target) {
            val state = level.getBlockState(currentDoor)
            if (state.block is TrapDoorBlock && state.getValue(BlockStateProperties.OPEN)) {
                level.setBlock(currentDoor, state.setValue(BlockStateProperties.OPEN, false), 3)
            }
            openedTrapdoor = null
        }
        target?.let { pos ->
            val state = level.getBlockState(pos)
            if (state.block is TrapDoorBlock && !state.getValue(BlockStateProperties.OPEN)) {
                level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, true), 3)
                openedTrapdoor = pos
            }
        }
    }

    private fun isTouchingShadow(): Boolean {
        val bounds = boundingBox
        val level = level()
        for (x in Mth.floor(bounds.minX)..Mth.floor(bounds.maxX)) {
            for (y in Mth.floor(bounds.minY)..Mth.floor(bounds.maxY)) {
                for (z in Mth.floor(bounds.minZ)..Mth.floor(bounds.maxZ)) {
                    if (level.getFluidState(BlockPos(x, y, z)).type === RunicWell.MELTING_SHADOW.get()) {
                        return true
                    }
                }
            }
        }
        return false
    }

    companion object {
        private const val HOME_TAG = "WellAmphibianHome"
        private const val HOME_SEARCH_INTERVAL = 200
        private const val HOME_SEARCH_RADIUS = 16
        private const val HOME_VERTICAL_SEARCH_RADIUS = 8
        private const val HOME_SEARCH_RADIUS_SQUARED = 256L
        private const val HOME_ROAM_RADIUS = 16
        private const val HOME_PATH_REUSE_DISTANCE_SQUARED = 9L
        private const val HOME_SPEED = 1.0
        private const val TRAPDOOR_LOOKAHEAD = 4
        private const val TRAPDOOR_CLOSE_DISTANCE = 1.5
        private const val WANDER_HORIZONTAL_RANGE = 10
        private const val WANDER_VERTICAL_RANGE = 7
        private const val WANDER_SPEED = 1.0
        private const val WANDER_INTERVAL = 40
        private val LAND_SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "well_amphibian_land_speed")
        private val LAND_SPEED_MODIFIER = AttributeModifier(
            LAND_SPEED_MODIFIER_ID,
            0.5,
            AttributeModifier.Operation.ADD_MULTIPLIED_BASE
        )

        private fun isNight(dayTime: Long): Boolean =
            dayTime % 24000L in 13000L..23000L
    }
}
