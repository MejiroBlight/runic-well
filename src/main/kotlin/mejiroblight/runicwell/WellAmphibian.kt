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
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.FenceBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.IronBarsBlock
import net.minecraft.world.level.block.WallBlock
import net.minecraft.world.level.pathfinder.Path
import net.minecraft.world.level.pathfinder.PathType
import net.minecraft.world.phys.AABB
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.level.gameevent.GameEvent

class WellAmphibian(type: EntityType<out WellAmphibian>, level: Level) : Axolotl(type, level) {
    private enum class Habitat {
        LAND,
        WATER,
        HOME
    }

    private enum class HabitatBehavior {
        RESTING,
        TURNING,
        WANDERING,
        FOLLOWING_PLAYER,
        LOOKING_AT_PLAYER,
        SWIMMING,
        SURFACING
    }

    private var habitat: Habitat? = null
    private var habitatTicksRemaining = 0
    private var remainingHabitats = emptyList<Habitat>()
    private var nextDestinationSearch = 0
    private var pathTarget: BlockPos? = null
    private var movementIntentTarget: BlockPos? = null
    private var pathTargetTicksRemaining = 0
    private var habitatTarget: BlockPos? = null
    private var landAnchor: BlockPos? = null
    private var homeSeat: BlockPos? = null
    private var forcedHomeSeat: BlockPos? = null
    private var habitatBehavior: HabitatBehavior? = null
    private var habitatBehaviorTicksRemaining = 0
    private var turnTargetYaw: Float? = null
    private var openedFenceGate: BlockPos? = null
    private var recoveryTarget: BlockPos? = null
    private var recoveryTicksRemaining = 0
    private var observedMovementTarget: BlockPos? = null
    private var bestDistanceToMovementTarget = Double.POSITIVE_INFINITY
    private var noProgressTicks = 0
    private val temporarilyBlockedTargets = mutableMapOf<BlockPos, Int>()

    init {
        goalSelector.availableGoals.toList().forEach { goalSelector.removeGoal(it.goal) }
        targetSelector.availableGoals.toList().forEach { targetSelector.removeGoal(it.goal) }
        setPathfindingMalus(PathType.FENCE, FENCE_PATH_BLOCK_MALUS)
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

    fun forceHomeAt(seat: BlockPos) {
        homeSeat = seat.immutable()
        forcedHomeSeat = seat.immutable()
        remainingHabitats = Habitat.entries.filter { it != Habitat.HOME }
            .shuffled(kotlin.random.Random(random.nextLong()))
        recoveryTarget = null
        recoveryTicksRemaining = 0
        temporarilyBlockedTargets.remove(seat)
        enterHabitat(Habitat.HOME)
        habitatTicksRemaining = randomInterval(BAIT_HOME_MIN_TICKS, BAIT_HOME_MAX_TICKS)
        habitatBehavior = HabitatBehavior.RESTING
        habitatBehaviorTicksRemaining = randomInterval(REST_MIN_TICKS, REST_MAX_TICKS)
        pathTarget = null
        movementIntentTarget = null
        nextDestinationSearch = 0
        resetMovementMonitor()
        navigation.stop()
        (level() as? ServerLevel)
            ?.takeIf { isNearHomeSeat(it, seat) }
            ?.let { snapToHomeSeat(it, seat) }
    }

    fun isAssignedHomeSeat(seat: BlockPos): Boolean =
        habitat == Habitat.HOME && homeSeat == seat

    fun isHomeAtSeat(seat: BlockPos): Boolean =
        isAssignedHomeSeat(seat) &&
            (level() as? ServerLevel)?.let { isAtHomeSeat(it, seat) } == true

    fun homeDebugState(): String =
        "habitat=$habitat, habitatTicks=$habitatTicksRemaining, homeSeat=$homeSeat, " +
            "target=$pathTarget, movementIntent=$movementIntentTarget, " +
            "navigation=${navigation.isInProgress}, navigationTarget=${navigation.targetPos}"

    override fun customServerAiStep() {
        val serverLevel = level() as? ServerLevel ?: return
        tickBlockedTargets()
        if (recoveryTarget != null) {
            runStuckRecovery(serverLevel)
            openFenceGateOnPath(serverLevel)
            return
        }
        if (hasMovementStalled()) {
            beginStuckRecovery(serverLevel)
            recoveryTarget?.let { runStuckRecovery(serverLevel) }
            openFenceGateOnPath(serverLevel)
            return
        }
        abandonTimedOutPathTarget()

        if (homeSeat == null) {
            homeSeat = findHomeSeat(serverLevel, blockPosition())
        }
        if (habitat == null) {
            val initialCycle = Habitat.entries.shuffled(kotlin.random.Random(random.nextLong()))
            remainingHabitats = initialCycle.drop(1)
            enterHabitat(initialCycle.first())
        }
        if (--habitatTicksRemaining <= 0) {
            if (remainingHabitats.isEmpty()) {
                remainingHabitats = Habitat.entries.filter { it != habitat }
                    .shuffled(kotlin.random.Random(random.nextLong()))
            }
            val next = remainingHabitats.first()
            remainingHabitats = remainingHabitats.drop(1)
            enterHabitat(next)
        }

        when (habitat) {
            Habitat.LAND -> runLandHabitat(serverLevel)
            Habitat.WATER -> runWaterHabitat(serverLevel)
            Habitat.HOME -> runHomeHabitat(serverLevel)
            null -> Unit
        }
        openFenceGateOnPath(serverLevel)
    }

    private fun enterHabitat(next: Habitat) {
        if (habitat == Habitat.HOME && next != Habitat.HOME) {
            forcedHomeSeat = null
        }
        habitat = next
        habitatTicksRemaining = randomInterval(HABITAT_MIN_TICKS, HABITAT_MAX_TICKS)
        nextDestinationSearch = 0
        pathTarget = null
        movementIntentTarget = null
        habitatTarget = null
        navigation.stop()
        landAnchor = if (next == Habitat.LAND && !isInSwimmableFluid()) blockPosition() else null
        startHabitatRoutine()
    }

    private fun runLandHabitat(level: ServerLevel) {
        if (!isLandable(level, blockPosition())) {
            val target = habitatTarget ?: findReachableShore(level, blockPosition())?.also {
                habitatTarget = it
            }
            if (target == null) {
                retryDestinationSearch()
                return
            }
            if (!moveToward(target, LAND_TRAVEL_SPEED)) return
            landAnchor = target
        } else if (landAnchor == null) {
            landAnchor = blockPosition()
        }
        runHabitatRoutine(level, Habitat.LAND)
    }

    private fun runWaterHabitat(level: ServerLevel) {
        if (!isInSwimmableFluid()) {
            val target = habitatTarget ?: findReachableWater(level, blockPosition())?.also {
                habitatTarget = it
            }
            if (target == null) {
                retryDestinationSearch()
                return
            }
            moveToward(target, WATER_TRAVEL_SPEED)
            return
        }
        habitatTarget = null
        runHabitatRoutine(level, Habitat.WATER)
    }

    private fun runHomeHabitat(level: ServerLevel) {
        val forcedSeat = forcedHomeSeat
        val seat = if (forcedSeat != null) {
            forcedSeat.takeIf {
                level.getBlockState(it).`is`(RunicWell.MOSS_SEAT.get())
            } ?: run {
                forcedHomeSeat = null
                homeSeat = null
                enterHabitat(Habitat.LAND)
                return
            }
        } else {
            homeSeat?.takeIf {
                level.getBlockState(it).`is`(RunicWell.MOSS_SEAT.get())
            } ?: findHomeSeat(level, blockPosition())?.also { homeSeat = it }
        }
        if (seat == null) {
            remainingHabitats = emptyList()
            enterHabitat(Habitat.LAND)
            return
        }
        if (isNearHomeSeat(level, seat)) {
            snapToHomeSeat(level, seat)
            navigation.stop()
            pathTarget = null
            movementIntentTarget = null
            habitatTarget = null
            consumeBaitAtHomeSeat(level, seat)
            runHabitatRoutine(level, Habitat.HOME)
            return
        }
        if (!isLandable(level, blockPosition())) {
            val shore = habitatTarget ?: findReachableShore(level, blockPosition())?.also {
                habitatTarget = it
            }
            if (shore == null) {
                retryDestinationSearch()
                return
            }
            moveToward(shore, LAND_TRAVEL_SPEED)
            return
        }
        habitatTarget = null
        val approach = findHomeApproach(level, seat)
        if (approach == null) return
        if (blockPosition() != approach && !moveToward(approach, LAND_TRAVEL_SPEED)) return
        snapToHomeSeat(level, seat)
        landAnchor = seat
        runHabitatRoutine(level, Habitat.HOME)
    }

    private fun isNearHomeSeat(level: ServerLevel, seat: BlockPos): Boolean {
        val seatState = level.getBlockState(seat)
        if (!seatState.`is`(RunicWell.MOSS_SEAT.get())) return false
        val horizontalDistanceSquared =
            (x - (seat.x + 0.5)) * (x - (seat.x + 0.5)) +
                (z - (seat.z + 0.5)) * (z - (seat.z + 0.5))
        return horizontalDistanceSquared <= HOME_SEAT_SNAP_DISTANCE_SQUARED &&
            y >= seat.y - HOME_SEAT_VERTICAL_SNAP_RANGE &&
            y <= seat.y + 1.0 + HOME_SEAT_VERTICAL_SNAP_RANGE
    }

    private fun snapToHomeSeat(level: ServerLevel, seat: BlockPos) {
        navigation.stop()
        val surfaceY = seat.y + level.getBlockState(seat)
            .getCollisionShape(level, seat)
            .max(Direction.Axis.Y)
        setPos(seat.x + 0.5, surfaceY, seat.z + 0.5)
        pathTarget = null
        movementIntentTarget = null
        pathTargetTicksRemaining = 0
        resetMovementMonitor()
    }

    private fun consumeBaitAtHomeSeat(level: ServerLevel, seat: BlockPos) {
        if (forcedHomeSeat != seat) return
        val seatEntity = level.getBlockEntity(seat) as? MossSeatBlockEntity ?: return
        if (seatEntity.takeBait().isEmpty) return
        level.playSound(
            null,
            this,
            SoundEvents.GENERIC_EAT,
            SoundSource.NEUTRAL,
            1.0f,
            0.8f + random.nextFloat() * 0.4f
        )
        habitatTicksRemaining = randomInterval(BAIT_HOME_MIN_TICKS, BAIT_HOME_MAX_TICKS)
        habitatBehavior = HabitatBehavior.RESTING
        habitatBehaviorTicksRemaining = randomInterval(REST_MIN_TICKS, REST_MAX_TICKS)
    }

    private fun findHomeApproach(level: ServerLevel, seat: BlockPos): BlockPos? {
        val candidates = HORIZONTAL_DIRECTIONS.asSequence()
            .map(seat::relative)
            .filter { isLandable(level, it) }
            .sortedBy { it.distSqr(blockPosition()) }
            .toList()
        return candidates.firstOrNull { createFenceAvoidingPath(level, it)?.canReach() == true }
            ?: candidates.firstOrNull { createFenceAvoidingPath(level, it) != null }
    }

    private fun isAtHomeSeat(level: ServerLevel, seat: BlockPos): Boolean {
        val seatState = level.getBlockState(seat)
        if (!seatState.`is`(RunicWell.MOSS_SEAT.get())) return false
        val surfaceY = seat.y + seatState.getCollisionShape(level, seat).max(Direction.Axis.Y)
        return kotlin.math.abs(x - (seat.x + 0.5)) <= HOME_SEAT_HORIZONTAL_TOLERANCE &&
            kotlin.math.abs(z - (seat.z + 0.5)) <= HOME_SEAT_HORIZONTAL_TOLERANCE &&
            kotlin.math.abs(y - surfaceY) <= HOME_SEAT_VERTICAL_TOLERANCE
    }

    private fun startHabitatRoutine() {
        habitatBehavior = null
        habitatBehaviorTicksRemaining = 0
        turnTargetYaw = null
    }

    private fun runHabitatRoutine(level: ServerLevel, currentHabitat: Habitat) {
        if (habitatBehaviorTicksRemaining <= 0 || habitatBehavior == null) {
            navigation.stop()
            pathTarget = null
            movementIntentTarget = null
            chooseHabitatBehavior(currentHabitat)
        }
        when (habitatBehavior) {
            HabitatBehavior.RESTING -> navigation.stop()
            HabitatBehavior.TURNING -> {
                navigation.stop()
                turnInPlace()
            }
            HabitatBehavior.LOOKING_AT_PLAYER -> {
                navigation.stop()
                lookAtNearbyPlayer(level)
            }
            HabitatBehavior.FOLLOWING_PLAYER -> followNearbyPlayer(level)
            HabitatBehavior.WANDERING,
            HabitatBehavior.SWIMMING,
            HabitatBehavior.SURFACING -> runMovementBehavior(level, currentHabitat)
            null -> Unit
        }
        habitatBehaviorTicksRemaining--
    }

    private fun runMovementBehavior(level: ServerLevel, currentHabitat: Habitat) {
        val target = pathTarget
        if (target != null) {
            if (navigation.isInProgress) return
            pathTarget = null
            movementIntentTarget = null
            habitatBehaviorTicksRemaining = 0
            return
        }

        val destination = when (habitatBehavior) {
            HabitatBehavior.WANDERING -> findReachableLandWanderTarget(
                level,
                if (currentHabitat == Habitat.HOME) homeSeat ?: blockPosition() else landAnchor ?: blockPosition()
            )
            HabitatBehavior.SWIMMING -> findRandomReachableWater(level, blockPosition())
            HabitatBehavior.SURFACING -> findReachableSurfaceWater(level, blockPosition())
            else -> null
        }
        if (destination == null) {
            habitatBehaviorTicksRemaining = 0
            return
        }
        moveTo(destination, if (currentHabitat == Habitat.WATER) WATER_TRAVEL_SPEED else LAND_TRAVEL_SPEED)
        if (pathTarget == null) habitatBehaviorTicksRemaining = 0
    }

    private fun followNearbyPlayer(level: ServerLevel) {
        val player = nearbyPlayer(level)
        if (player == null) {
            navigation.stop()
            movementIntentTarget = null
            return
        }
        lookControl.setLookAt(player, 10.0f, maxHeadXRot.toFloat())
        if (distanceToSqr(player) <= FOLLOW_STOP_DISTANCE_SQUARED) {
            navigation.stop()
            pathTarget = null
            movementIntentTarget = null
        } else {
            val target = player.blockPosition()
            if (pathTarget != target || !navigation.isInProgress) moveTo(target, LAND_TRAVEL_SPEED)
        }
    }

    private fun lookAtNearbyPlayer(level: ServerLevel) {
        val player = nearbyPlayer(level)
        if (player != null) {
            lookControl.setLookAt(player, 10.0f, maxHeadXRot.toFloat())
        }
    }

    private fun nearbyPlayer(level: ServerLevel): Player? =
        level.getEntitiesOfClass(Player::class.java, boundingBox.inflate(PLAYER_SEARCH_RADIUS))
            .asSequence()
            .filter { it.isAlive && !it.isSpectator }
            .minByOrNull { distanceToSqr(it) }

    private fun chooseHabitatBehavior(currentHabitat: Habitat) {
        val choices = when (currentHabitat) {
            Habitat.LAND -> listOf(
                HabitatBehavior.WANDERING,
                HabitatBehavior.RESTING,
                HabitatBehavior.TURNING,
                HabitatBehavior.FOLLOWING_PLAYER,
                HabitatBehavior.LOOKING_AT_PLAYER
            )
            Habitat.WATER -> listOf(
                HabitatBehavior.SWIMMING,
                HabitatBehavior.RESTING,
                HabitatBehavior.SURFACING
            )
            Habitat.HOME -> listOf(
                HabitatBehavior.RESTING,
                HabitatBehavior.TURNING,
                HabitatBehavior.LOOKING_AT_PLAYER
            )
        }
        val behavior = choices[random.nextInt(choices.size)]
        habitatBehavior = behavior
        habitatBehaviorTicksRemaining = when (behavior) {
            HabitatBehavior.RESTING -> randomInterval(REST_MIN_TICKS, REST_MAX_TICKS)
            HabitatBehavior.TURNING -> randomInterval(TURN_MIN_TICKS, TURN_MAX_TICKS)
            HabitatBehavior.WANDERING,
            HabitatBehavior.SWIMMING,
            HabitatBehavior.SURFACING,
            HabitatBehavior.FOLLOWING_PLAYER,
            HabitatBehavior.LOOKING_AT_PLAYER -> randomInterval(WANDER_MIN_TICKS, WANDER_MAX_TICKS)
        }
        turnTargetYaw = if (behavior == HabitatBehavior.TURNING) random.nextFloat() * 360.0f else null
    }

    private fun moveToward(destination: BlockPos, speed: Double): Boolean {
        if (isNear(destination)) {
            pathTarget = null
            movementIntentTarget = null
            nextDestinationSearch = 0
            navigation.stop()
            return true
        }
        if (nextDestinationSearch > 0) {
            nextDestinationSearch--
            return false
        }
        if (pathTarget != destination || !navigation.isInProgress) {
            moveTo(destination, speed)
        }
        return false
    }

    private fun retryDestinationSearch() {
        if (nextDestinationSearch <= 0) {
            nextDestinationSearch = DESTINATION_RETRY_TICKS
        } else {
            nextDestinationSearch--
        }
    }

    private fun abandonTimedOutPathTarget() {
        val target = pathTarget ?: return
        if (isNear(target)) return

        pathTargetTicksRemaining--
        if (pathTargetTicksRemaining > 0) return

        navigation.stop()
        pathTarget = null
        movementIntentTarget = null
        pathTargetTicksRemaining = 0
        nextDestinationSearch = 0
        when {
            habitat == Habitat.HOME -> nextDestinationSearch = DESTINATION_RETRY_TICKS
            habitatTarget != null -> habitatTicksRemaining = 1
            else -> habitatBehaviorTicksRemaining = 0
        }
    }

    private fun hasMovementStalled(): Boolean {
        val target = movementIntentTarget ?: pathTarget
        if (target == null || isNear(target)) {
            resetMovementMonitor()
            return false
        }

        if (observedMovementTarget != target) {
            observedMovementTarget = target
            bestDistanceToMovementTarget = distanceToMovementTarget(target)
            noProgressTicks = 0
            return false
        }

        val currentDistance = distanceToMovementTarget(target)
        if (currentDistance <= bestDistanceToMovementTarget - STUCK_DISTANCE_PROGRESS_SQUARED) {
            bestDistanceToMovementTarget = currentDistance
            noProgressTicks = 0
            return false
        }

        noProgressTicks++
        return noProgressTicks >= STUCK_MOVEMENT_TICKS
    }

    private fun beginStuckRecovery(level: ServerLevel) {
        val blockedTarget = movementIntentTarget ?: pathTarget
        val shouldLeaveCurrentHabitat = habitatTarget != null

        navigation.stop()
        pathTarget = null
        movementIntentTarget = null
        pathTargetTicksRemaining = 0
        nextDestinationSearch = 0
        habitatTarget = null
        blockedTarget?.let {
            temporarilyBlockedTargets[it.immutable()] = BLOCKED_TARGET_COOLDOWN_TICKS
        }
        if (shouldLeaveCurrentHabitat && habitat != null) {
            remainingHabitats = emptyList()
            habitatTicksRemaining = 1
        } else {
            habitatBehaviorTicksRemaining = 0
        }
        resetMovementMonitor()

        val escape = findStuckEscapeTarget(level, blockedTarget)
        if (escape == null) {
            val yaw = blockedTarget?.let(::yawAwayFrom) ?: random.nextFloat() * 360.0f
            setYaw(yaw)
            habitatBehavior = HabitatBehavior.TURNING
            habitatBehaviorTicksRemaining = TURN_MIN_TICKS
            turnTargetYaw = yaw
            return
        }

        recoveryTarget = escape
        recoveryTicksRemaining = STUCK_RECOVERY_TICKS
        faceToward(escape)
    }

    private fun runStuckRecovery(level: ServerLevel) {
        val target = recoveryTarget ?: return
        if (isNear(target) || recoveryTicksRemaining-- <= 0) {
            navigation.stop()
            recoveryTarget = null
            recoveryTicksRemaining = 0
            pathTarget = null
            movementIntentTarget = null
            pathTargetTicksRemaining = 0
            nextDestinationSearch = 0
            habitatBehaviorTicksRemaining = 0
            resetMovementMonitor()
            return
        }

        if (nextDestinationSearch > 0) {
            nextDestinationSearch--
        } else if (pathTarget != target || !navigation.isInProgress) {
            moveTo(target, if (isInSwimmableFluid()) WATER_TRAVEL_SPEED else LAND_TRAVEL_SPEED)
        }
    }

    private fun findStuckEscapeTarget(level: ServerLevel, blockedTarget: BlockPos?): BlockPos? {
        val origin = blockPosition()
        val awayX = blockedTarget?.let { origin.x - it.x }?.toDouble() ?: 0.0
        val awayZ = blockedTarget?.let { origin.z - it.z }?.toDouble() ?: 0.0
        val candidates = buildList {
            for (distance in 1..2) {
                for (direction in HORIZONTAL_DIRECTIONS) {
                    for (verticalOffset in -1..1) {
                        val candidate = origin.relative(direction, distance).offset(0, verticalOffset, 0)
                        val valid = if (isInSwimmableFluid()) {
                            isSwimmableFluid(level.getFluidState(candidate)) &&
                                isCollisionFreeAt(level, candidate)
                        } else {
                            isLandable(level, candidate)
                        }
                        if (valid) add(candidate)
                    }
                }
            }
        }.sortedWith(
            compareByDescending<BlockPos> {
                (it.x - origin.x) * awayX + (it.z - origin.z) * awayZ
            }.thenBy { it.distSqr(origin) }
        )

        return candidates.firstOrNull { createFenceAvoidingPath(level, it) != null }
    }

    private fun distanceToMovementTarget(target: BlockPos): Double {
        val dx = x - (target.x + 0.5)
        val dy = y - target.y
        val dz = z - (target.z + 0.5)
        return dx * dx + dy * dy + dz * dz
    }

    private fun tickBlockedTargets() {
        val iterator = temporarilyBlockedTargets.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value <= 1) {
                iterator.remove()
            } else {
                entry.setValue(entry.value - 1)
            }
        }
    }

    private fun faceToward(pos: BlockPos) {
        val dx = pos.x + 0.5 - x
        val dz = pos.z + 0.5 - z
        setYaw(Mth.wrapDegrees(
            (kotlin.math.atan2(dz, dx) * 180.0 / Math.PI - 90.0).toFloat()
        ))
    }

    private fun setYaw(yaw: Float) {
        yRot = Mth.wrapDegrees(yaw)
        yBodyRot = yRot
        yHeadRot = yRot
    }

    private fun yawAwayFrom(pos: BlockPos): Float {
        val dx = x - (pos.x + 0.5)
        val dz = z - (pos.z + 0.5)
        return Mth.wrapDegrees(
            (kotlin.math.atan2(dz, dx) * 180.0 / Math.PI - 90.0).toFloat()
        )
    }

    private fun resetMovementMonitor() {
        observedMovementTarget = null
        bestDistanceToMovementTarget = Double.POSITIVE_INFINITY
        noProgressTicks = 0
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
        val level = level() as? ServerLevel ?: return
        if (isTemporarilyBlocked(destination)) {
            navigation.stop()
            pathTarget = null
            movementIntentTarget = null
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            resetMovementMonitor()
            return
        }
        movementIntentTarget = destination
        openFenceGateToward(level, destination)
        val path = createFenceAvoidingPath(level, destination)
        if (path == null) {
            pathTarget = null
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            navigation.stop()
            return
        }
        if (!navigation.moveTo(path, speed)) {
            pathTarget = null
            nextDestinationSearch = DESTINATION_RETRY_TICKS
            return
        }
        if (pathTarget != destination) {
            pathTargetTicksRemaining = PATH_TARGET_TIMEOUT_TICKS
        }
        pathTarget = destination
    }

    private fun createFenceAvoidingPath(level: ServerLevel, destination: BlockPos): Path? {
        if (isTemporarilyBlocked(destination) || isForbiddenPathBlock(level, destination)) return null
        return navigation.createPath(destination, 0)
            ?.takeIf { hasNoFenceCollisions(level, it) }
    }

    private fun hasNoFenceCollisions(level: ServerLevel, path: Path): Boolean {
        for (index in path.nextNodeIndex until path.nodeCount) {
            val nodePos = path.getNodePos(index)
            if (index == path.nextNodeIndex && nodePos == blockPosition()) continue
            if (isTemporarilyBlocked(nodePos)) return false
            if (isForbiddenPathBlock(level, nodePos)) return false
            if (!isCollisionFreeAt(level, nodePos)) return false
        }
        return true
    }

    private fun isForbiddenPathBlock(level: Level, pos: BlockPos): Boolean {
        val state = level.getBlockState(pos)
        return state.block is FenceBlock ||
            state.block is IronBarsBlock ||
            state.block is WallBlock ||
            (state.block is FenceGateBlock && !state.getValue(FenceGateBlock.OPEN))
    }

    private fun isTemporarilyBlocked(pos: BlockPos): Boolean =
        temporarilyBlockedTargets.keys.any { it.distSqr(pos) <= BLOCKED_TARGET_RADIUS_SQUARED }

    private fun isNear(pos: BlockPos): Boolean =
        blockPosition().distSqr(pos) <= DESTINATION_ARRIVAL_DISTANCE_SQUARED &&
            isCollisionFreeAt(level(), pos)

    private fun findReachableWater(level: ServerLevel, origin: BlockPos): BlockPos? =
        nearbyFluidPositions(level, origin)
            .sortedBy { it.distSqr(origin) }
            .take(MAX_PATH_CANDIDATES)
            .let { candidates -> findPathTarget(candidates) ?: candidates.firstOrNull() }

    private fun findHomeSeat(level: ServerLevel, origin: BlockPos): BlockPos? {
        val candidates = buildList {
            for (x in origin.x - HOME_SEARCH_RADIUS..origin.x + HOME_SEARCH_RADIUS) {
                for (y in origin.y - HOME_VERTICAL_SEARCH_RADIUS..origin.y + HOME_VERTICAL_SEARCH_RADIUS) {
                    for (z in origin.z - HOME_SEARCH_RADIUS..origin.z + HOME_SEARCH_RADIUS) {
                        val pos = BlockPos(x, y, z)
                        if (origin.distSqr(pos) <= HOME_SEARCH_RADIUS_SQUARED &&
                            level.hasChunkAt(pos) &&
                            level.getBlockState(pos).`is`(RunicWell.MOSS_SEAT.get()) &&
                            !isSeatOccupied(level, pos) &&
                            isLandable(level, pos.above())
                        ) {
                            add(pos)
                        }
                    }
                }
            }
        }.sortedBy { it.distSqr(origin) }
            .take(MAX_PATH_CANDIDATES)
        return candidates.firstOrNull { navigation.createPath(it.above(), 0)?.canReach() == true }
            ?: candidates.firstOrNull { navigation.createPath(it.above(), 0) != null }
            ?: candidates.firstOrNull()
    }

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
            .toList()
            .let(::findPathTarget)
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
        return findPathTarget(candidates.shuffled(kotlin.random.Random(random.nextLong()))
            .take(MAX_PATH_CANDIDATES)
            .toList())
    }

    private fun findRandomReachableWater(level: ServerLevel, origin: BlockPos): BlockPos? =
        findPathTarget(nearbyFluidPositions(level, origin)
            .filter { it.distSqr(origin) > 0.0 && it.distSqr(origin) <= WATER_WANDER_RADIUS_SQUARED }
            .shuffled(kotlin.random.Random(random.nextLong()))
            .take(MAX_PATH_CANDIDATES)
            )

    private fun findReachableSurfaceWater(level: ServerLevel, origin: BlockPos): BlockPos? =
        findPathTarget(nearbyFluidPositions(level, origin)
            .filter { level.getFluidState(it.above()).isEmpty }
            .sortedBy { it.distSqr(origin) }
            .take(MAX_PATH_CANDIDATES)
            )

    private fun findPathTarget(candidates: List<BlockPos>): BlockPos? =
        candidates.firstOrNull { navigation.createPath(it, 0)?.canReach() == true }
            ?: candidates.firstOrNull { navigation.createPath(it, 0) != null }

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
        if (state.block is FenceBlock || state.block is IronBarsBlock ||
            !state.fluidState.isEmpty || !state.getCollisionShape(level, pos).isEmpty
        ) return false
        if (level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty) return false
        return isCollisionFreeAt(level, pos)
    }

    private fun isCollisionFreeAt(level: Level, pos: BlockPos): Boolean {
        val targetBounds = boundingBox.move(
            pos.x + 0.5 - x,
            pos.y.toDouble() - y,
            pos.z + 0.5 - z
        )
        return level.noCollision(this, targetBounds)
    }

    private fun openFenceGateToward(level: ServerLevel, destination: BlockPos) {
        val origin = blockPosition()
        val dx = destination.x - origin.x
        val dz = destination.z - origin.z
        val lengthSquared = (dx * dx + dz * dz).toDouble()
        if (lengthSquared == 0.0) return

        var closestGate: BlockPos? = null
        var closestProgress = Double.POSITIVE_INFINITY
        for (x in maxOf(minOf(origin.x, destination.x), origin.x - FENCE_GATE_LOOKAHEAD)..
            minOf(maxOf(origin.x, destination.x), origin.x + FENCE_GATE_LOOKAHEAD)
        ) {
            for (y in origin.y - 1..origin.y + 2) {
                for (z in maxOf(minOf(origin.z, destination.z), origin.z - FENCE_GATE_LOOKAHEAD)..
                    minOf(maxOf(origin.z, destination.z), origin.z + FENCE_GATE_LOOKAHEAD)
                ) {
                    val pos = BlockPos(x, y, z)
                    val state = level.getBlockState(pos)
                    if (state.block !is FenceGateBlock || state.getValue(FenceGateBlock.OPEN)) continue
                    if (!isNearFenceGate(pos)) continue
                    val offsetX = x - origin.x
                    val offsetZ = z - origin.z
                    val progress = (offsetX * dx + offsetZ * dz) / lengthSquared
                    if (progress !in 0.0..1.0) continue
                    val cross = offsetX * dz - offsetZ * dx
                    if (cross * cross / lengthSquared > FENCE_GATE_PATH_TOLERANCE_SQUARED) continue
                    if (progress < closestProgress) {
                        closestProgress = progress
                        closestGate = pos
                    }
                }
            }
        }
        closestGate?.let { setFenceGateOpen(level, it, true) }
    }

    private fun openFenceGateOnPath(level: ServerLevel) {
        val path = navigation.path
        var target: BlockPos? = null
        if (path != null) {
            val start = path.nextNodeIndex
            val end = minOf(path.nodeCount, start + FENCE_GATE_LOOKAHEAD)
            for (index in start until end) {
                val pos = path.getNodePos(index)
                val state = level.getBlockState(pos)
                if (state.block is FenceGateBlock) {
                    target = pos
                    break
                }
            }
        }

        val currentGate = openedFenceGate
        if (currentGate != null && currentGate != target &&
            boundingBox.inflate(FENCE_GATE_CLOSE_DISTANCE).contains(currentGate.center)
        ) {
            target = currentGate
        }
        if (currentGate != null && currentGate != target) {
            val state = level.getBlockState(currentGate)
            if (state.block is FenceGateBlock &&
                state.getValue(FenceGateBlock.OPEN) &&
                !state.getValue(FenceGateBlock.POWERED)
            ) {
                setFenceGateOpen(level, currentGate, false)
            }
            openedFenceGate = null
        }
        target?.let { pos ->
            val state = level.getBlockState(pos)
            if (state.block is FenceGateBlock &&
                !state.getValue(FenceGateBlock.OPEN) &&
                isNearFenceGate(pos)
            ) {
                setFenceGateOpen(level, pos, true)
            }
        }
    }

    private fun isNearFenceGate(pos: BlockPos): Boolean {
        val dx = x - (pos.x + 0.5)
        val dz = z - (pos.z + 0.5)
        return dx * dx + dz * dz <= FENCE_GATE_OPEN_DISTANCE_SQUARED
    }

    private fun setFenceGateOpen(level: ServerLevel, pos: BlockPos, open: Boolean) {
        val state = level.getBlockState(pos)
        if (state.block !is FenceGateBlock || state.getValue(FenceGateBlock.OPEN) == open) return
        val updatedState = state.setValue(FenceGateBlock.OPEN, open)
        if (!level.setBlock(pos, updatedState, Block.UPDATE_ALL)) return
        val sound = if (open) SoundEvents.FENCE_GATE_OPEN else SoundEvents.FENCE_GATE_CLOSE
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0f, 1.0f)
        val gameEvent = if (open) GameEvent.BLOCK_OPEN else GameEvent.BLOCK_CLOSE
        level.gameEvent(gameEvent, pos, GameEvent.Context.of(updatedState))
        openedFenceGate = if (open) pos else null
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
        private const val DESTINATION_ARRIVAL_DISTANCE_SQUARED = 0L
        private const val DESTINATION_RETRY_TICKS = 20
        private const val PATH_TARGET_TIMEOUT_TICKS = 100
        private const val FENCE_PATH_BLOCK_MALUS = -1.0f
        private const val STUCK_MOVEMENT_TICKS = 40
        private const val STUCK_DISTANCE_PROGRESS_SQUARED = 0.04
        private const val STUCK_RECOVERY_TICKS = 120
        private const val BLOCKED_TARGET_COOLDOWN_TICKS = 200
        private const val BLOCKED_TARGET_RADIUS_SQUARED = 1L
        private const val HOME_SEAT_HORIZONTAL_TOLERANCE = 0.15
        private const val HOME_SEAT_VERTICAL_TOLERANCE = 0.08
        private const val HOME_SEAT_SNAP_DISTANCE_SQUARED = 0.64
        private const val HOME_SEAT_VERTICAL_SNAP_RANGE = 0.7
        private const val BAIT_HOME_MIN_TICKS = 6000
        private const val BAIT_HOME_MAX_TICKS = 12000
        private const val HABITAT_MIN_TICKS = 100
        private const val HABITAT_MAX_TICKS = 200
        private const val REST_MIN_TICKS = 100
        private const val REST_MAX_TICKS = 300
        private const val TURN_MIN_TICKS = 40
        private const val TURN_MAX_TICKS = 100
        private const val WANDER_MIN_TICKS = 80
        private const val WANDER_MAX_TICKS = 160
        private const val PLAYER_SEARCH_RADIUS = 12.0
        private const val FOLLOW_STOP_DISTANCE_SQUARED = 4.0
        private const val TURN_RATE = 2.5f
        private const val WATER_TRAVEL_SPEED = 1.0
        private const val LAND_TRAVEL_SPEED = 1.0
        private const val FENCE_GATE_LOOKAHEAD = 4
        private const val FENCE_GATE_PATH_TOLERANCE_SQUARED = 1.0
        private const val FENCE_GATE_OPEN_DISTANCE_SQUARED = 4.0
        private const val FENCE_GATE_CLOSE_DISTANCE = 1.5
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
