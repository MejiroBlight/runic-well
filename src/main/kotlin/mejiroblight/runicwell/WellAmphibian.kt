package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.damagesource.DamageTypes
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.animal.axolotl.Axolotl
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.pathfinder.PathType
import net.minecraft.world.phys.AABB
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource

class WellAmphibian(type: EntityType<out WellAmphibian>, level: Level) : Axolotl(type, level) {
    private enum class TravelPhase {
        STAYING_ON_LAND,
        SEEKING_WATER,
        STAYING_IN_WATER,
        SEEKING_LAND
    }

    private enum class HabitatBehavior {
        RESTING,
        TURNING,
        WANDERING
    }

    private data class LandDestination(val position: BlockPos, val routineAnchor: BlockPos)

    private var travelPhase: TravelPhase? = null
    private var phaseTicksRemaining = 0
    private var nextDestinationSearch = 0
    private var pathTarget: BlockPos? = null
    private var landAnchor: BlockPos? = null
    private var habitatBehavior: HabitatBehavior? = null
    private var habitatBehaviorTicksRemaining = 0
    private var wanderDelayTicks = 0
    private var turnTargetYaw: Float? = null
    private var stayingAfterMeal = false
    private var mealTarget: BlockPos? = null
    private var openedTrapdoor: BlockPos? = null

    init {
        setPathfindingMalus(PathType.TRAPDOOR, 0.0f)
        setPathfindingMalus(PathType.WATER, 0.0f)
        setPathfindingMalus(PathType.WATER_BORDER, 0.0f)
    }

    override fun isInvulnerableTo(source: DamageSource): Boolean =
        source.`is`(DamageTypes.DROWN) ||
            source.`is`(DamageTypes.DRY_OUT) ||
            super.isInvulnerableTo(source)

    override fun isInWater(): Boolean = super.isInWater() || isTouchingSwimmableFluid()

    override fun isInWaterOrBubble(): Boolean = super.isInWaterOrBubble() || isTouchingSwimmableFluid()

    override fun mobInteract(player: Player, hand: InteractionHand): InteractionResult {
        val heldItem = player.getItemInHand(hand)
        if (heldItem.`is`(Items.BUCKET) || heldItem.`is`(Items.WATER_BUCKET)) {
            return InteractionResult.PASS
        }
        return super.mobInteract(player, hand)
    }

    override fun canBeAffected(effectInstance: MobEffectInstance): Boolean =
        !effectInstance.`is`(MobEffects.WITHER) &&
            !effectInstance.`is`(MobEffects.BLINDNESS) &&
            super.canBeAffected(effectInstance)

    fun interruptForMeal(seat: BlockPos) {
        mealTarget = seat.immutable()
        pathTarget = null
        nextDestinationSearch = 0
        navigation.stop()
    }

    override fun customServerAiStep() {
        val serverLevel = level() as? ServerLevel ?: return
        val meal = mealTarget
        if (meal != null) {
            seekMeal(serverLevel, meal)
            openTrapdoorOnPath(serverLevel)
            return
        }

        if (travelPhase == null) {
            enterPhase(
                if (isInSwimmableFluid()) TravelPhase.STAYING_IN_WATER else TravelPhase.STAYING_ON_LAND
            )
        }

        when (travelPhase) {
            TravelPhase.STAYING_ON_LAND -> {
                if (isInSwimmableFluid()) {
                    enterPhase(TravelPhase.STAYING_IN_WATER)
                } else {
                    if (!stayingAfterMeal) runHabitatRoutine(serverLevel, inWater = false)
                    if (--phaseTicksRemaining <= 0) enterPhase(TravelPhase.SEEKING_WATER)
                }
            }
            TravelPhase.SEEKING_WATER -> seekWater(serverLevel)
            TravelPhase.STAYING_IN_WATER -> {
                if (!isInSwimmableFluid() || --phaseTicksRemaining <= 0) {
                    enterPhase(TravelPhase.SEEKING_LAND)
                } else {
                    runHabitatRoutine(serverLevel, inWater = true)
                }
            }
            TravelPhase.SEEKING_LAND -> seekLand(serverLevel)
            null -> Unit
        }
        val isWandering = pathTarget != null && habitatBehavior == HabitatBehavior.WANDERING
        if ((travelPhase == TravelPhase.STAYING_ON_LAND || travelPhase == TravelPhase.STAYING_IN_WATER) &&
            !isWandering
        ) {
            navigation.stop()
        }
        openTrapdoorOnPath(serverLevel)
    }

    private fun enterPhase(phase: TravelPhase) {
        travelPhase = phase
        phaseTicksRemaining = if (
            phase == TravelPhase.STAYING_ON_LAND || phase == TravelPhase.STAYING_IN_WATER
        ) {
            MIN_STAY_TICKS + random.nextInt(MAX_STAY_TICKS - MIN_STAY_TICKS + 1)
        } else {
            0
        }
        nextDestinationSearch = 0
        pathTarget = null
        navigation.stop()
        when (phase) {
            TravelPhase.STAYING_ON_LAND -> {
                landAnchor = landAnchor ?: blockPosition()
                startHabitatRoutine()
                stayingAfterMeal = false
            }
            TravelPhase.SEEKING_WATER -> {
                landAnchor = null
                startHabitatRoutine()
                stayingAfterMeal = false
            }
            TravelPhase.STAYING_IN_WATER -> {
                startHabitatRoutine()
            }
            TravelPhase.SEEKING_LAND -> startHabitatRoutine()
        }
    }

    private fun seekWater(level: ServerLevel) {
        if (isInSwimmableFluid()) {
            enterPhase(TravelPhase.STAYING_IN_WATER)
            return
        }

        val target = pathTarget
        if (target != null && !navigation.isInProgress) {
            if (isNear(target)) {
                pathTarget = null
                nextDestinationSearch = DESTINATION_RETRY_TICKS
            } else {
                moveTo(target, WATER_TRAVEL_SPEED)
            }
        }
        if (pathTarget != null) return
        if (nextDestinationSearch > 0) {
            nextDestinationSearch--
            return
        }

        val destination = findReachableWater(level, blockPosition())
        if (destination == null) {
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            return
        }
        moveTo(destination, WATER_TRAVEL_SPEED)
    }

    private fun seekLand(level: ServerLevel) {
        val target = pathTarget
        if (!isInSwimmableFluid() && target != null && isNear(target)) {
            enterPhase(TravelPhase.STAYING_ON_LAND)
            return
        }
        if (target != null && !navigation.isInProgress) {
            if (isNear(target)) {
                pathTarget = null
                nextDestinationSearch = DESTINATION_RETRY_TICKS
            } else {
                moveTo(target, LAND_TRAVEL_SPEED)
            }
        }
        if (pathTarget != null) return
        if (nextDestinationSearch > 0) {
            nextDestinationSearch--
            return
        }

        val destination = findLandDestination(level, blockPosition())
        if (destination == null) {
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            return
        }
        landAnchor = destination.routineAnchor
        moveTo(destination.position, LAND_TRAVEL_SPEED)
    }

    private fun seekMeal(level: ServerLevel, seat: BlockPos) {
        val seatEntity = level.getBlockEntity(seat) as? MossSeatBlockEntity
        if (seatEntity?.hasBait != true) {
            mealTarget = null
            enterPhase(if (isInSwimmableFluid()) TravelPhase.STAYING_IN_WATER else TravelPhase.STAYING_ON_LAND)
            return
        }

        val target = pathTarget
        if (!isInSwimmableFluid() && target != null && isNear(target)) {
            val eaten = seatEntity.takeBait()
            mealTarget = null
            if (!eaten.isEmpty) {
                level.playSound(null, blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.0f, 1.0f)
                landAnchor = seat
                enterPhase(TravelPhase.STAYING_ON_LAND)
                phaseTicksRemaining = MEAL_STAY_TICKS
                stayingAfterMeal = true
            } else {
                enterPhase(TravelPhase.STAYING_ON_LAND)
            }
            return
        }
        if (target != null && navigation.isInProgress) return
        if (nextDestinationSearch > 0) {
            nextDestinationSearch--
            return
        }

        val destination = findHomeDestination(level, seat)
        if (destination == null) {
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            return
        }
        moveTo(destination, LAND_TRAVEL_SPEED)
    }

    private fun startHabitatRoutine() {
        habitatBehavior = null
        habitatBehaviorTicksRemaining = 0
        wanderDelayTicks = 0
        turnTargetYaw = null
    }

    private fun runHabitatRoutine(level: ServerLevel, inWater: Boolean) {
        val target = pathTarget
        if (target != null) {
            if (navigation.isInProgress) return
            pathTarget = null
            habitatBehaviorTicksRemaining = 0
        }

        if (habitatBehaviorTicksRemaining <= 0) chooseHabitatBehavior()
        when (habitatBehavior) {
            HabitatBehavior.RESTING -> navigation.stop()
            HabitatBehavior.TURNING -> {
                navigation.stop()
                turnInPlace()
            }
            HabitatBehavior.WANDERING -> {
                if (wanderDelayTicks > 0) {
                    wanderDelayTicks--
                } else {
                    val destination = if (inWater) {
                        findRandomReachableWater(level, blockPosition())
                    } else {
                        findReachableLandWanderTarget(level, landAnchor ?: blockPosition())
                    }
                    if (destination == null) {
                        habitatBehaviorTicksRemaining = 0
                    } else {
                        moveTo(destination, if (inWater) WATER_TRAVEL_SPEED else LAND_TRAVEL_SPEED)
                    }
                }
            }
            null -> Unit
        }
        habitatBehaviorTicksRemaining--
    }

    private fun chooseHabitatBehavior() {
        val previous = habitatBehavior
        val choices = HabitatBehavior.entries
            .filter { it != previous }
            .flatMap { behavior ->
                if (behavior == HabitatBehavior.RESTING) listOf(behavior, behavior) else listOf(behavior)
            }
        val behavior = choices[random.nextInt(choices.size)]
        habitatBehavior = behavior
        habitatBehaviorTicksRemaining = when (behavior) {
            HabitatBehavior.RESTING ->
                randomInterval(REST_MIN_TICKS, REST_MAX_TICKS)
            HabitatBehavior.TURNING ->
                randomInterval(TURN_MIN_TICKS, TURN_MAX_TICKS)
            HabitatBehavior.WANDERING ->
                randomInterval(WANDER_MIN_TICKS, WANDER_MAX_TICKS)
        }
        wanderDelayTicks = if (behavior == HabitatBehavior.WANDERING) {
            randomInterval(WANDER_DELAY_MIN_TICKS, WANDER_DELAY_MAX_TICKS)
        } else {
            0
        }
        turnTargetYaw = if (behavior == HabitatBehavior.TURNING) random.nextFloat() * 360.0f else null
    }

    private fun turnInPlace() {
        val targetYaw = turnTargetYaw ?: return
        val difference = Mth.wrapDegrees(targetYaw - yRot)
        if (kotlin.math.abs(difference) <= TURN_RATE) {
            yRot = targetYaw
            turnTargetYaw = random.nextFloat() * 360.0f
        } else {
            yRot = Mth.wrapDegrees(yRot + difference.coerceIn(-TURN_RATE, TURN_RATE))
        }
        yBodyRot = yRot
        yHeadRot = yRot
    }

    private fun moveTo(destination: BlockPos, speed: Double) {
        val path = navigation.createPath(destination, 0)
        if (path?.canReach() != true) {
            pathTarget = null
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            navigation.stop()
            return
        }
        navigation.moveTo(
            destination.x + 0.5,
            destination.y.toDouble(),
            destination.z + 0.5,
            speed
        )
        pathTarget = destination
    }

    private fun isNear(pos: BlockPos): Boolean =
        blockPosition().distSqr(pos) <= DESTINATION_ARRIVAL_DISTANCE_SQUARED

    private fun findReachableWater(level: ServerLevel, origin: BlockPos): BlockPos? =
        nearbyFluidPositions(level, origin)
            .sortedBy { it.distSqr(origin) }
            .take(MAX_PATH_CANDIDATES)
            .firstOrNull { navigation.createPath(it, 0)?.canReach() == true }

    private fun findLandDestination(level: ServerLevel, origin: BlockPos): LandDestination? {
        if (random.nextBoolean()) {
            val homeCandidates = buildList {
                for (x in origin.x - HOME_SEARCH_RADIUS..origin.x + HOME_SEARCH_RADIUS) {
                    for (y in origin.y - HOME_VERTICAL_SEARCH_RADIUS..origin.y + HOME_VERTICAL_SEARCH_RADIUS) {
                        for (z in origin.z - HOME_SEARCH_RADIUS..origin.z + HOME_SEARCH_RADIUS) {
                            val pos = BlockPos(x, y, z)
                            if (origin.distSqr(pos) <= HOME_SEARCH_RADIUS_SQUARED &&
                                level.hasChunkAt(pos) &&
                                level.getBlockState(pos).`is`(RunicWell.MOSS_SEAT.get()) &&
                                !isSeatOccupied(level, pos)
                            ) {
                                add(pos)
                            }
                        }
                    }
                }
            }
            for (seat in homeCandidates.sortedBy { it.distSqr(origin) }.take(MAX_PATH_CANDIDATES)) {
                val destination = findHomeDestination(level, seat) ?: continue
                return LandDestination(destination, seat)
            }
        }

        val shore = findReachableShore(level, origin) ?: return null
        return LandDestination(shore, shore)
    }

    private fun findHomeDestination(level: ServerLevel, pos: BlockPos): BlockPos? =
        HORIZONTAL_DIRECTIONS.asSequence()
            .map(pos::relative)
            .firstOrNull { isLandable(level, it) && navigation.createPath(it, 0)?.canReach() == true }

    private fun isSeatOccupied(level: ServerLevel, pos: BlockPos): Boolean =
        level.getEntitiesOfClass(WellAmphibian::class.java, AABB(pos).inflate(SEAT_OCCUPANCY_RADIUS))
            .any { it.isAlive && it !== this }

    private fun findReachableShore(level: ServerLevel, origin: BlockPos): BlockPos? {
        val candidates = buildSet {
            for (fluidPos in nearbyFluidPositions(level, origin)) {
                for (direction in HORIZONTAL_DIRECTIONS) {
                    val adjacent = fluidPos.relative(direction)
                    add(adjacent)
                    add(adjacent.above())
                }
            }
        }
        return candidates.asSequence()
            .filter { isLandable(level, it) }
            .sortedBy { it.distSqr(origin) }
            .take(MAX_PATH_CANDIDATES)
            .firstOrNull { navigation.createPath(it, 0)?.canReach() == true }
    }

    private fun findReachableLandWanderTarget(level: ServerLevel, anchor: BlockPos): BlockPos? {
        val candidates = buildList {
            for (x in anchor.x - LAND_WANDER_RADIUS..anchor.x + LAND_WANDER_RADIUS) {
                for (y in anchor.y - LAND_WANDER_VERTICAL_RANGE..anchor.y + LAND_WANDER_VERTICAL_RANGE) {
                    for (z in anchor.z - LAND_WANDER_RADIUS..anchor.z + LAND_WANDER_RADIUS) {
                        val pos = BlockPos(x, y, z)
                        if (pos != anchor && anchor.distSqr(pos) <= LAND_WANDER_RADIUS_SQUARED &&
                            isLandable(level, pos)
                        ) {
                            add(pos)
                        }
                    }
                }
            }
        }
        return candidates.shuffled(kotlin.random.Random(random.nextLong()))
            .take(MAX_PATH_CANDIDATES)
            .firstOrNull { navigation.createPath(it, 0)?.canReach() == true }
    }

    private fun findRandomReachableWater(level: ServerLevel, origin: BlockPos): BlockPos? =
        nearbyFluidPositions(level, origin)
            .filter { it.distSqr(origin) > 0.0 && it.distSqr(origin) <= WATER_WANDER_RADIUS_SQUARED }
            .shuffled(kotlin.random.Random(random.nextLong()))
            .take(MAX_PATH_CANDIDATES)
            .firstOrNull { navigation.createPath(it, 0)?.canReach() == true }

    private fun nearbyFluidPositions(level: ServerLevel, origin: BlockPos): List<BlockPos> =
        buildList {
            for (x in origin.x - WATER_SEARCH_RADIUS..origin.x + WATER_SEARCH_RADIUS) {
                for (y in origin.y - WATER_VERTICAL_SEARCH_RADIUS..origin.y + WATER_VERTICAL_SEARCH_RADIUS) {
                    for (z in origin.z - WATER_SEARCH_RADIUS..origin.z + WATER_SEARCH_RADIUS) {
                        val pos = BlockPos(x, y, z)
                        if (origin.distSqr(pos) <= WATER_SEARCH_RADIUS_SQUARED &&
                            level.hasChunkAt(pos) &&
                            isSwimmableFluid(level.getFluidState(pos))
                        ) {
                            add(pos)
                        }
                    }
                }
            }
        }

    private fun isLandable(level: ServerLevel, pos: BlockPos): Boolean {
        val state = level.getBlockState(pos)
        if (!state.fluidState.isEmpty || !state.getCollisionShape(level, pos).isEmpty) return false
        return !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty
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

    private fun isInSwimmableFluid(): Boolean = isInWaterOrBubble

    private fun isTouchingSwimmableFluid(): Boolean {
        val bounds = boundingBox
        val level = level()
        for (x in Mth.floor(bounds.minX)..Mth.floor(bounds.maxX)) {
            for (y in Mth.floor(bounds.minY)..Mth.floor(bounds.maxY)) {
                for (z in Mth.floor(bounds.minZ)..Mth.floor(bounds.maxZ)) {
                    if (isSwimmableFluid(level.getFluidState(BlockPos(x, y, z)))) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun isSwimmableFluid(state: FluidState): Boolean =
        state.`is`(FluidTags.WATER) ||
            state.type === RunicWell.MELTING_SHADOW.get() ||
            state.type === RunicWell.FLOWING_MELTING_SHADOW.get()

    companion object {
        private const val HOME_SEARCH_RADIUS = 16
        private const val HOME_VERTICAL_SEARCH_RADIUS = 8
        private const val HOME_SEARCH_RADIUS_SQUARED = 256L
        private const val SEAT_OCCUPANCY_RADIUS = 1.25
        private const val WATER_SEARCH_RADIUS = 16
        private const val WATER_VERTICAL_SEARCH_RADIUS = 8
        private const val WATER_SEARCH_RADIUS_SQUARED = 256L
        private const val LAND_WANDER_RADIUS = 2
        private const val LAND_WANDER_VERTICAL_RANGE = 2
        private const val LAND_WANDER_RADIUS_SQUARED = 4L
        private const val WATER_WANDER_RADIUS_SQUARED = 16L
        private const val MAX_PATH_CANDIDATES = 64
        private const val DESTINATION_ARRIVAL_DISTANCE_SQUARED = 2L
        private const val DESTINATION_RETRY_TICKS = 20
        private const val MEAL_STAY_TICKS = 1200
        private const val MIN_STAY_TICKS = 600
        private const val MAX_STAY_TICKS = 800
        private const val REST_MIN_TICKS = 100
        private const val REST_MAX_TICKS = 300
        private const val TURN_MIN_TICKS = 40
        private const val TURN_MAX_TICKS = 100
        private const val WANDER_MIN_TICKS = 80
        private const val WANDER_MAX_TICKS = 160
        private const val WANDER_DELAY_MIN_TICKS = 20
        private const val WANDER_DELAY_MAX_TICKS = 60
        private const val TURN_RATE = 2.5f
        private const val WATER_TRAVEL_SPEED = 1.0
        private const val LAND_TRAVEL_SPEED = 1.0
        private const val TRAPDOOR_LOOKAHEAD = 4
        private const val TRAPDOOR_CLOSE_DISTANCE = 1.5
        private val HORIZONTAL_DIRECTIONS = listOf(
            Direction.NORTH,
            Direction.SOUTH,
            Direction.EAST,
            Direction.WEST
        )
    }

    private fun randomInterval(minimum: Int, maximum: Int): Int =
        minimum + random.nextInt(maximum - minimum + 1)
}
