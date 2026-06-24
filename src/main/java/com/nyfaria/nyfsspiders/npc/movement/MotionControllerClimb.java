package com.nyfaria.nyfsspiders.npc.movement;

import com.google.gson.JsonElement;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.math.vector.Vector3f;
import com.hypixel.hytale.protocol.BlockMaterial;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.modules.collision.BlockCollisionData;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.splitvelocity.VelocityConfig;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.asset.builder.BuilderDescriptorState;
import com.hypixel.hytale.server.npc.asset.builder.BuilderSupport;
import com.hypixel.hytale.server.npc.movement.MotionKind;
import com.hypixel.hytale.server.npc.movement.Steering;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.movement.controllers.MotionControllerBase;
import com.hypixel.hytale.server.npc.movement.controllers.ProbeMoveData;
import com.hypixel.hytale.server.npc.movement.controllers.builders.BuilderMotionControllerBase;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.spawning.SpawnTestResult;
import com.hypixel.hytale.server.spawning.SpawningContext;

import javax.annotation.Nonnull;
import java.util.logging.Level;

public class MotionControllerClimb extends MotionControllerBase {
    public static final String TYPE = "Climb";
    private static final HytaleLogger LOGGER = NPCPlugin.get().getLogger();

    protected static final int COLLISION_MATERIALS = 4;
    protected static final int WALKING_MATERIALS = 5;
    protected static final int WALKING_MATERIALS_RELAXED = 13;

    protected final double climbSpeed;
    protected final double maxVerticalSpeed;
    protected final double acceleration;
    protected final double maxRotationSpeed;
    protected final double surfaceProbeDistance;

    protected final Vector3d surfaceNormal = new Vector3d(0, 1, 0);
    protected final Vector3d previousNormal = new Vector3d(0, 1, 0);
    protected boolean onSurface = true;
    protected double fallSpeed = 0;

    // Sticky wall timer - prevents immediately falling off wall back to ground
    protected int wallStickyTicks = 0;
    protected static final int WALL_STICKY_DURATION = 60; // Stay sticky for 60 ticks (3 seconds at 20 TPS) after getting on wall

    protected final Vector3d tmpProbeVec = new Vector3d();
    protected final Vector3d tmpProbePos = new Vector3d();
    protected final CollisionResult tmpCollisionResult = new CollisionResult();

    public MotionControllerClimb(@Nonnull BuilderSupport builderSupport, @Nonnull BuilderMotionControllerClimb builder) {
        super(builderSupport, builder);
        this.climbSpeed = builder.getClimbSpeed();
        this.maxVerticalSpeed = builder.getMaxVerticalSpeed();
        this.acceleration = builder.getAcceleration();
        this.maxRotationSpeed = builder.getMaxRotationSpeed();
        this.surfaceProbeDistance = builder.getSurfaceProbeDistance();
        setGravity(builder.getGravity());

        // CRITICAL: Enable 3D pathfinding
        this.componentSelector.assign(1.0, 1.0, 1.0);
        this.planarComponentSelector.assign(1.0, 1.0, 1.0);

        LOGGER.at(Level.INFO).log("MotionControllerClimb created: climbSpeed=%.1f, maxHorizontal=%.1f",
                climbSpeed, maxHorizontalSpeed);
    }

    @Override
    @Nonnull
    public String getType() {
        return TYPE;
    }

    // CRITICAL: Return false for 3D pathfinding (26 directions)
    @Override
    public boolean is2D() {
        return false;
    }

    @Override
    public void spawned() {
        onSurface = true;
        surfaceNormal.assign(0, 1, 0);
        setMotionKind(MotionKind.STANDING);
        LOGGER.at(Level.INFO).log("MotionControllerClimb: Spider spawned, is2D=%s, componentSelector=%s",
                is2D(), getComponentSelector());
    }

    @Override
    public double getWanderVerticalMovementRatio() {
        return 0.5; // Allow significant vertical wandering
    }

    @Override
    @Nonnull
    public MotionController.VerticalRange getDesiredVerticalRange(@Nonnull Ref<EntityStore> ref,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        TransformComponent transform = componentAccessor.getComponent(ref, TransformComponent.getComponentType());
        assert transform != null;
        double y = transform.getPosition().getY();
        // Allow climbing up to 50 blocks above current position
        verticalRange.assign(y, Math.max(0, y - 50), Math.min(320, y + 50));
        return verticalRange;
    }

    private final MotionController.VerticalRange verticalRange = new MotionController.VerticalRange();

    @Override
    public void updateModelParameters(Ref<EntityStore> ref, Model model, @Nonnull Box boundingBox,
            ComponentAccessor<EntityStore> componentAccessor) {
        super.updateModelParameters(ref, model, boundingBox, componentAccessor);
    }

    @Override
    public void constrainRotations(Role role, @Nonnull TransformComponent transform) {
        // Allow pitch/roll when on walls/ceilings
        if (onSurface && surfaceNormal.y < 0.9) {
            // Could add pitch/roll based on surface normal here
        } else {
            Vector3f rotation = transform.getRotation();
            rotation.setPitch(0.0f);
            rotation.setRoll(0.0f);
        }
    }

    @Override
    public void forceVelocity(@Nonnull Vector3d velocity, VelocityConfig velocityConfig, boolean ignoreDamping) {
        super.forceVelocity(velocity, velocityConfig, ignoreDamping);
        onSurface = false;
    }

    @Override
    public boolean onGround() {
        return onSurface && surfaceNormal.y > 0.7;
    }

    @Override
    public boolean inAir() {
        return !onSurface;
    }

    @Override
    public boolean inWater() {
        return false;
    }

    @Override
    public double getCurrentSpeed() {
        return moveSpeed;
    }

    @Override
    public double getCurrentTurnRadius() {
        return 0;
    }

    @Override
    public float getMaxClimbAngle() {
        return 90.0f; // Can climb vertical walls
    }

    @Override
    public float getMaxSinkAngle() {
        return 90.0f;
    }

    @Override
    public double getMaximumSpeed() {
        return maxHorizontalSpeed * effectHorizontalSpeedMultiplier;
    }

    @Override
    public boolean canRestAtPlace() {
        return onSurface;
    }

    @Override
    public double getDesiredAltitudeWeight() {
        return 0.5;
    }

    @Override
    public double getHeightOverGround() {
        return 0;
    }

    @Override
    public boolean estimateVelocity(@Nonnull Steering steering, @Nonnull Vector3d velocityOut) {
        if (steering.hasTranslation()) {
            velocityOut.assign(steering.getTranslation()).scale(getCurrentSpeed());
            return true;
        }
        velocityOut.assign(Vector3d.ZERO);
        return false;
    }

    public boolean isOnSurface() {
        return onSurface;
    }

    @Nonnull
    public Vector3d getSurfaceNormal() {
        return surfaceNormal;
    }

    @Override
    protected boolean isFastMotionKind(double speed) {
        double threshold = fastMotionThreshold * maxHorizontalSpeed;
        return speed > threshold;
    }

    @Override
    public void updateMovementState(@Nonnull Ref<EntityStore> ref, @Nonnull MovementStates movementStates,
            @Nonnull Steering steering, @Nonnull Vector3d velocity,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        super.updateMovementState(ref, movementStates, steering, velocity, componentAccessor);

        // Mark as climbing when on non-ground surfaces
        if (onSurface && surfaceNormal.y < 0.7) {
            movementStates.climbing = true;
        }
    }

    @Override
    protected double computeMove(@Nonnull Ref<EntityStore> ref, @Nonnull Role role,
            Steering steering, double dt, Vector3d translation,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {

        saveMotionKind();
        previousNormal.assign(surfaceNormal);

        Vector3d direction = steering.getTranslation();
        boolean hasTarget = steering.hasTranslation() && direction != null && direction.squaredLength() > 0.0001;

        if (direction == null || !isValidVector(direction)) {
            direction = Vector3d.ZERO;
        }

        // Handle external forces FIRST
        if (!forceVelocity.equals(Vector3d.ZERO) || !appliedVelocities.isEmpty()) {
            if (!isValidVector(forceVelocity) || forceVelocity.squaredLength() > 10000) {
                forceVelocity.assign(Vector3d.ZERO);
                appliedVelocities.clear();
            } else {
                return computeForceMove(dt, translation);
            }
        }

        if (cachedMovementBlocked) {
            translation.assign(Vector3d.ZERO);
            return dt;
        }

        // Store for surface movement
        this.componentAccessor = componentAccessor;

        // Update surface detection
        detectSurface(componentAccessor);

        // Debug logging (reduced frequency)
        if (Math.random() < 0.005) {
            LOGGER.at(Level.INFO).log("Climb computeMove: direction=(%.2f, %.2f, %.2f), onSurface=%s, surfaceNormal=(%.2f, %.2f, %.2f), hasTarget=%s",
                    direction.x, direction.y, direction.z, onSurface, surfaceNormal.x, surfaceNormal.y, surfaceNormal.z, hasTarget);
        }

        double maxSpeed = climbSpeed * effectHorizontalSpeedMultiplier;
        double dirLength = direction.length();
        double targetSpeed = Math.min(dirLength * maxSpeed, maxSpeed);

        if (onSurface) {
            // ON A SURFACE - move along it

            // Accelerate toward target speed
            if (moveSpeed < targetSpeed) {
                moveSpeed = Math.min(moveSpeed + acceleration * dt, targetSpeed);
            } else if (moveSpeed > targetSpeed) {
                moveSpeed = Math.max(moveSpeed - acceleration * dt, targetSpeed);
            }

            if (moveSpeed < epsilonSpeed || dirLength < 0.001) {
                // No movement direction - but if we're on a wall and have no target,
                // we might want to stay still or climb
                moveSpeed = 0;
                setMotionKind(MotionKind.STANDING);
                translation.assign(Vector3d.ZERO);

                // Special case: if on wall and pathfinder is stuck, try climbing UP
                if (!hasTarget && Math.abs(surfaceNormal.y) < 0.5) {
                    // On a wall with no direction - pathfinder may be stuck
                    // Try climbing up to get to a better position
                    if (Math.random() < 0.02) {
                        LOGGER.at(Level.INFO).log("ON WALL - Pathfinder stuck, climbing UP! normal=(%.2f,%.2f,%.2f)",
                                surfaceNormal.x, surfaceNormal.y, surfaceNormal.z);
                    }
                    moveSpeed = climbSpeed * 0.5;
                    translation.y = moveSpeed * dt;
                    translation.x = 0;
                    translation.z = 0;
                    setMotionKind(MotionKind.ASCENDING);
                }
            } else {
                // We have a direction to move

                // KEY FIX: If on ground and target is above us, we need to actually walk toward a wall
                // The pathfinder may give us a vertical direction but we can't go vertical from ground
                if (surfaceNormal.y > 0.7) {
                    // On ground - check if target is above
                    double hLen = Math.sqrt(direction.x * direction.x + direction.z * direction.z);

                    if (direction.y > 0.3) {
                        // Target has significant vertical component (player is above)
                        // We need to find a wall to climb
                        Vector3d wallDir = findNearestWallDirection(componentAccessor);
                        if (wallDir != null && hLen < 0.5) {
                            // If we have little horizontal direction and found a wall, go to the wall
                            if (Math.random() < 0.02) {
                                LOGGER.at(Level.INFO).log("TARGET ABOVE - Walking toward wall! dir=(%.2f,%.2f,%.2f)",
                                        wallDir.x, wallDir.y, wallDir.z);
                            }
                            // Override direction to walk toward the wall
                            direction.assign(wallDir);
                        }
                        // If we have horizontal direction already, follow it (might be leading to a wall)
                    }
                    // Otherwise, just walk horizontally toward the target
                    // computeSurfaceMovement will handle ignoring the Y component
                }

                // Calculate movement along surface
                computeSurfaceMovement(direction, dt, translation);

                // Clamp translation
                double maxMove = maxSpeed * dt * 2.0;
                if (translation.squaredLength() > maxMove * maxMove) {
                    translation.setLength(maxMove);
                }

                // Set motion kind based on surface and movement
                if (surfaceNormal.y > 0.7) {
                    setMotionKind(MotionKind.MOVING);
                } else if (translation.y > 0.01) {
                    setMotionKind(MotionKind.ASCENDING);
                } else if (translation.y < -0.01) {
                    setMotionKind(MotionKind.DESCENDING);
                } else {
                    setMotionKind(MotionKind.MOVING);
                }
            }
            fallSpeed = 0;

        } else {
            // IN THE AIR - apply gravity and fall!
            fallSpeed = Math.min(fallSpeed + gravity * dt, maxVerticalSpeed);

            // Minimal air control
            double airControl = 0.1;
            translation.x = direction.x * maxSpeed * airControl * dt;
            translation.z = direction.z * maxSpeed * airControl * dt;
            translation.y = -fallSpeed * dt;

            // Clamp fall
            if (translation.y < -maxVerticalSpeed * dt) {
                translation.y = -maxVerticalSpeed * dt;
            }

            setMotionKind(MotionKind.DROPPING);
            moveSpeed *= 0.95;
        }

        // Final validation
        if (!isValidVector(translation) || translation.squaredLength() > 100) {
            translation.assign(Vector3d.ZERO);
        }


        return dt;
    }

    /**
     * Find the direction to the nearest climbable wall.
     * Returns null if no wall is found within range.
     */
    protected Vector3d findNearestWallDirection(ComponentAccessor<EntityStore> componentAccessor) {
        double searchRange = 10.0; // Search up to 10 blocks away for a wall
        double nearestDist = Double.MAX_VALUE;
        Vector3d bestDirection = null;

        // Check all 4 horizontal directions
        double[][] directions = {
            {1, 0, 0},   // East
            {-1, 0, 0},  // West
            {0, 0, 1},   // South
            {0, 0, -1}   // North
        };

        for (double[] dir : directions) {
            tmpProbeVec.assign(dir[0] * searchRange, 0, dir[2] * searchRange);

            tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
            CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
            if (collision != null && canClimbSurface(collision)) {
                double dist = collision.collisionStart * searchRange;
                if (dist < nearestDist) {
                    nearestDist = dist;
                    if (bestDirection == null) {
                        bestDirection = new Vector3d();
                    }
                    bestDirection.assign(dir[0], 0, dir[2]);
                }
            }
        }

        // Also check diagonals
        double[][] diagonals = {
            {1, 0, 1},
            {1, 0, -1},
            {-1, 0, 1},
            {-1, 0, -1}
        };

        for (double[] dir : diagonals) {
            double len = Math.sqrt(dir[0]*dir[0] + dir[2]*dir[2]);
            tmpProbeVec.assign(dir[0]/len * searchRange, 0, dir[2]/len * searchRange);

            tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
            CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
            if (collision != null && canClimbSurface(collision)) {
                double dist = collision.collisionStart * searchRange;
                if (dist < nearestDist) {
                    nearestDist = dist;
                    if (bestDirection == null) {
                        bestDirection = new Vector3d();
                    }
                    bestDirection.assign(dir[0]/len, 0, dir[2]/len);
                }
            }
        }

        return bestDirection;
    }

    protected void computeSurfaceMovement(Vector3d direction, double dt, Vector3d translation) {
        double dist = moveSpeed * dt;

        // No direction = no movement
        double dirLen = direction.length();
        if (dirLen < 0.001) {
            translation.assign(Vector3d.ZERO);
            return;
        }

        // Normalize the direction
        double ndx = direction.x / dirLen;
        double ndy = direction.y / dirLen;
        double ndz = direction.z / dirLen;

        // CASE 1: On ground (floor) - move horizontally
        if (surfaceNormal.y > 0.7) {
            double hLen = Math.sqrt(ndx * ndx + ndz * ndz);
            if (hLen > 0.01) {
                // Has horizontal component - walk in that direction
                translation.x = (ndx / hLen) * dist;
                translation.y = 0;
                translation.z = (ndz / hLen) * dist;
            } else if (Math.abs(ndy) > 0.5) {
                // Direction is mostly vertical - spider wants to go up or down but is on ground
                // Stay still and let the main logic find a wall
                translation.assign(Vector3d.ZERO);
            } else {
                // Very small direction - stay still
                translation.assign(Vector3d.ZERO);
            }
            return;
        }

        // CASE 2: On a wall (normal is mostly horizontal)
        if (Math.abs(surfaceNormal.y) < 0.7) {
            // SIMPLIFIED APPROACH: When on a wall, the key insight is:
            // - If target has a Y component (above/below), we should primarily climb UP or DOWN
            // - The pathfinder's horizontal direction guides us along the wall edge

            // The raw direction from pathfinder to target
            // ndy > 0 means target is ABOVE us, ndy < 0 means BELOW

            // Determine if we should climb UP or DOWN based on target's Y position relative to us
            double climbDirection = 0;

            if (ndy > 0.1) {
                // Target is above us - CLIMB UP
                climbDirection = 1.0;
            } else if (ndy < -0.1) {
                // Target is below us - CLIMB DOWN
                climbDirection = -1.0;
            }

            // Calculate horizontal movement along the wall (perpendicular to wall normal)
            // Remove the component of direction that goes into/out of the wall
            double dotWithWall = ndx * surfaceNormal.x + ndz * surfaceNormal.z;
            double horizX = ndx - dotWithWall * surfaceNormal.x;
            double horizZ = ndz - dotWithWall * surfaceNormal.z;
            double horizLen = Math.sqrt(horizX * horizX + horizZ * horizZ);

            // Normalize horizontal component
            if (horizLen > 0.01) {
                horizX /= horizLen;
                horizZ /= horizLen;
            } else {
                horizX = 0;
                horizZ = 0;
            }

            // Calculate final movement: combination of climbing (Y) and sideways movement (along wall)
            // Weight climbing more heavily when target is above/below us
            double climbWeight = Math.abs(ndy);
            double horizWeight = Math.sqrt(ndx*ndx + ndz*ndz);
            double totalWeight = climbWeight + horizWeight;

            if (totalWeight > 0.01) {
                climbWeight /= totalWeight;
                horizWeight /= totalWeight;
            } else {
                // No valid direction - don't move
                translation.assign(Vector3d.ZERO);
                return;
            }

            // Final translation
            translation.x = horizX * horizWeight * dist;
            translation.y = climbDirection * climbWeight * dist;
            translation.z = horizZ * horizWeight * dist;

            // Add stronger movement INTO the wall to stay attached
            // This prevents the spider from floating away when climbing
            double pushFactor = 0.05;
            translation.x -= surfaceNormal.x * pushFactor;
            translation.z -= surfaceNormal.z * pushFactor;

            if (Math.random() < 0.01) {
                LOGGER.at(Level.INFO).log("WALL CLIMB: dir=(%.2f,%.2f,%.2f) climbDir=%.1f climbW=%.2f horizW=%.2f -> trans=(%.2f,%.2f,%.2f)",
                        ndx, ndy, ndz, climbDirection, climbWeight, horizWeight,
                        translation.x, translation.y, translation.z);
            }
            return;
        }

        // CASE 3: On ceiling - move horizontally
        if (surfaceNormal.y < -0.5) {
            double hLen = Math.sqrt(ndx * ndx + ndz * ndz);
            if (hLen > 0.001) {
                translation.x = (ndx / hLen) * dist;
                translation.y = 0;
                translation.z = (ndz / hLen) * dist;
            } else {
                translation.assign(Vector3d.ZERO);
            }
            return;
        }

        // Fallback
        translation.assign(Vector3d.ZERO);
    }

    // Store componentAccessor for use in computeSurfaceMovement
    private ComponentAccessor<EntityStore> componentAccessor;

    protected double computeForceMove(double dt, Vector3d translation) {
        // Clamp force velocity to prevent extreme jumps
        double maxForceSpeed = 20.0;
        if (forceVelocity.squaredLength() > maxForceSpeed * maxForceSpeed) {
            forceVelocity.setLength(maxForceSpeed);
        }

        translation.assign(forceVelocity).scale(dt);

        // Skip reflection-based access - just clear applied velocities for safety
        // The random jumps were likely caused by corrupted velocity data
        appliedVelocities.clear();

        if (onSurface && forceVelocity.y < 0) {
            translation.y = 0;
            forceVelocity.y = 0;
        } else {
            forceVelocity.y -= gravity * dt;
        }

        // Decay horizontal force velocity
        forceVelocity.x *= 0.9;
        forceVelocity.z *= 0.9;

        // Clear very small forces
        if (forceVelocity.squaredLength() < 0.01) {
            forceVelocity.assign(Vector3d.ZERO);
        }

        onSurface = false;
        return dt;
    }

    @Override
    protected double executeMove(@Nonnull Ref<EntityStore> ref, @Nonnull Role role,
            double dt, Vector3d translation, @Nonnull ComponentAccessor<EntityStore> componentAccessor) {

        if (!isValidVector(translation)) {
            translation.assign(Vector3d.ZERO);
            return dt;
        }

        if (translation.squaredLength() < 1e-10) {
            return dt;
        }

        lastValidPosition.assign(position);

        collisionResult.setCollisionByMaterial(COLLISION_MATERIALS,
                isRelaxedMoveConstraints ? WALKING_MATERIALS_RELAXED : WALKING_MATERIALS);

        boolean avoidDamage = isAvoidingBlockDamage() && canAct(ref, componentAccessor);
        boolean oldDamageState = collisionResult.setDamageBlocking(avoidDamage);

        CollisionModule.findCollisions(collisionBoundingBox, position, translation, false,
                collisionResult, componentAccessor);

        collisionResult.setDamageBlocking(oldDamageState);

        BlockCollisionData collision = collisionResult.getFirstBlockCollision();

        if (collision == null) {
            // No collision - move full distance
            position.add(translation);

            // CRITICAL: When on a wall and moving along it, we need to stay pressed against the wall
            // Otherwise the spider will float away from the wall
            boolean onWall = onSurface && Math.abs(surfaceNormal.y) < 0.5;
            if (onWall) {
                // Probe toward the wall to stay attached
                double wallProbeDistance = 0.4;
                tmpProbeVec.assign(
                    -surfaceNormal.x * wallProbeDistance,
                    0,
                    -surfaceNormal.z * wallProbeDistance
                );

                tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
                CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                        tmpCollisionResult, componentAccessor);

                BlockCollisionData wallCheck = tmpCollisionResult.getFirstBlockCollision();
                if (wallCheck != null && canClimbSurface(wallCheck)) {
                    // Wall is still there - snap toward it to stay attached
                    // Use more aggressive snapping (0.8 instead of 0.5)
                    double snapDist = wallCheck.collisionStart * wallProbeDistance * 0.8;
                    position.x -= surfaceNormal.x * snapDist;
                    position.z -= surfaceNormal.z * snapDist;
                } else {
                    // Lost the wall - need to find another surface or fall
                    if (!detectSurfaceForced(componentAccessor)) {
                        onSurface = false;
                        fallSpeed = 0;
                    }
                }
            } else if (onSurface && !detectSurfaceForced(componentAccessor)) {
                // Not on wall - check if we left any surface
                onSurface = false;
                fallSpeed = 0;
            }
        } else {
            // Hit something - move to collision point
            position.assign(collision.collisionPoint);

            // Check if we hit a climbable surface
            if (canClimbSurface(collision)) {
                // Transition to this surface!
                Vector3d oldNormal = new Vector3d().assign(surfaceNormal);
                boolean wasOnWall = Math.abs(surfaceNormal.y) < 0.5;
                boolean hitWall = Math.abs(collision.collisionNormal.y) < 0.5;
                boolean hitFloor = collision.collisionNormal.y > 0.7;

                // CRITICAL FIX: If we're on a wall with sticky ticks, DON'T transition to floor!
                // This prevents oscillation where the spider keeps bouncing between wall and ground.
                if (wasOnWall && wallStickyTicks > 0 && hitFloor) {
                    // We're on a wall and hit the floor, but we have sticky ticks
                    // Stay on the wall instead - just move back slightly
                    position.assign(lastValidPosition);
                    // Keep surfaceNormal unchanged (stay on wall)
                    isObstructed = false;
                } else {
                    // Normal surface transition
                    onSurface = true;
                    surfaceNormal.assign(collision.collisionNormal);
                    fallSpeed = 0;
                    isObstructed = false;

                    // If we transitioned from ground to wall, or between walls, set sticky timer
                    if (hitWall) {
                        // Only log if we weren't already on this wall (avoid spam)
                        boolean differentWall = Math.abs(oldNormal.x - surfaceNormal.x) > 0.5
                                             || Math.abs(oldNormal.z - surfaceNormal.z) > 0.5
                                             || oldNormal.y > 0.5;

                        if (differentWall) {
                            wallStickyTicks = WALL_STICKY_DURATION;

                            // Log when getting ON a wall (limit to once per second randomly)
                            if (Math.random() < 0.05) {
                                LOGGER.at(Level.INFO).log("Spider GOT ON wall! Was normal=(%.2f,%.2f,%.2f), Now=(%.2f,%.2f,%.2f) stickyTicks=%d",
                                        oldNormal.x, oldNormal.y, oldNormal.z,
                                        surfaceNormal.x, surfaceNormal.y, surfaceNormal.z, wallStickyTicks);
                            }
                        } else {
                            // Same wall - just refresh sticky ticks
                            wallStickyTicks = WALL_STICKY_DURATION;
                        }
                    } else if (!wasOnWall || Math.abs(oldNormal.y - surfaceNormal.y) > 0.3) {
                        // Transitioned from wall to non-wall, or between non-walls
                        wallStickyTicks = 0;

                        // Log transitions (occasionally)
                        if (Math.random() < 0.02) {
                            LOGGER.at(Level.INFO).log("Wall transition! Old normal=(%.2f,%.2f,%.2f) New normal=(%.2f,%.2f,%.2f) stickyTicks=%d",
                                    oldNormal.x, oldNormal.y, oldNormal.z,
                                    surfaceNormal.x, surfaceNormal.y, surfaceNormal.z, wallStickyTicks);
                        }
                    }
                }
            } else {
                isObstructed = true;
            }
        }

        // Validate position
        if (!isValidPosition(position, componentAccessor)) {
            position.assign(lastValidPosition);
            isObstructed = true;
        }

        processTriggers(ref, collisionResult, collision == null ? 1.0 : collision.collisionStart, componentAccessor);

        return dt;
    }

    protected boolean detectSurface(ComponentAccessor<EntityStore> componentAccessor) {
        // Probe distances - use reasonable values
        final double GROUND_PROBE = 0.5;  // Probe down half a block to find ground
        final double WALL_PROBE = 0.3;    // Increased probe distance for walls

        // Store the current state before detection
        boolean wasOnWall = onSurface && Math.abs(surfaceNormal.y) < 0.5;
        Vector3d previousNormalCopy = new Vector3d().assign(surfaceNormal);

        // Decrement sticky timer
        if (wallStickyTicks > 0) {
            wallStickyTicks--;
        }

        // CRITICAL: If we were on a wall and have sticky ticks, KEEP us on the wall
        // unless we've clearly moved away from it. This prevents oscillation.
        if (wasOnWall && wallStickyTicks > 0) {
            // Keep the same surface normal - just stay on the wall
            // The spider will only leave the wall when:
            // 1. wallStickyTicks runs out, OR
            // 2. executeMove detects a collision with a different surface
            onSurface = true;
            // Don't change surfaceNormal - keep it as it was
            return true;
        }

        // STEP 1: Check all walls first (spiders prefer walls!)
        double[][] wallDirs = {{1,0,0}, {-1,0,0}, {0,0,1}, {0,0,-1}};

        BlockCollisionData nearestWall = null;
        double nearestWallDist = Double.MAX_VALUE;
        Vector3d nearestWallNormal = new Vector3d();

        for (double[] dir : wallDirs) {
            tmpProbeVec.assign(dir[0] * WALL_PROBE, 0, dir[2] * WALL_PROBE);
            tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
            CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
            if (collision != null && collision.collisionStart < 0.8 && canClimbSurface(collision)) {
                double dist = collision.collisionStart * WALL_PROBE;
                if (dist < nearestWallDist) {
                    nearestWallDist = dist;
                    nearestWall = collision;
                    nearestWallNormal.assign(collision.collisionNormal);
                }
            }
        }

        // If we found a wall and we're close to it, use it
        // Increased threshold from 0.7 to 0.9 to make wall attachment more reliable
        if (nearestWall != null && nearestWallDist < WALL_PROBE * 0.9) {
            onSurface = true;
            surfaceNormal.assign(nearestWallNormal);
            wallStickyTicks = WALL_STICKY_DURATION;
            return true;
        }

        // STEP 2: Check for ground - probe straight down
        tmpProbeVec.assign(0, -GROUND_PROBE, 0);
        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
        CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                tmpCollisionResult, componentAccessor);
        BlockCollisionData groundCollision = tmpCollisionResult.getFirstBlockCollision();

        // Are we close enough to the ground? Allow more distance to prevent floating
        if (groundCollision != null && groundCollision.collisionStart < 0.8 && canClimbSurface(groundCollision)) {
            // SNAP to ground - move down to be ON the surface
            double dropDist = groundCollision.collisionStart * GROUND_PROBE;
            // Allow snapping from further away to prevent floating
            if (dropDist > 0.005 && dropDist < 0.45) {
                position.y -= dropDist;  // Snap down to ground
            }

            // Only log if we actually were on a wall before (not during oscillation)
            if (wasOnWall && wallStickyTicks <= 0) {
                LOGGER.at(Level.WARNING).log("Spider FELL OFF wall to ground! Was normal=(%.2f,%.2f,%.2f), Now=(0.00,1.00,0.00)",
                        previousNormalCopy.x, previousNormalCopy.y, previousNormalCopy.z);
            }

            onSurface = true;
            surfaceNormal.assign(0, 1, 0);
            wallStickyTicks = 0;
            return true;
        }

        // STEP 3: Check ceiling
        tmpProbeVec.assign(0, GROUND_PROBE, 0);
        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
        CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                tmpCollisionResult, componentAccessor);
        BlockCollisionData ceilingCollision = tmpCollisionResult.getFirstBlockCollision();

        if (ceilingCollision != null && ceilingCollision.collisionStart < 0.4 && canClimbSurface(ceilingCollision)) {
            onSurface = true;
            surfaceNormal.assign(0, -1, 0);
            return true;
        }

        // STEP 4: Not touching anything - in the air
        onSurface = false;
        return false;
    }

    /**
     * Force-detect surfaces, ignoring sticky ticks.
     * Used in executeMove to verify we're actually still on a surface.
     */
    protected boolean detectSurfaceForced(ComponentAccessor<EntityStore> componentAccessor) {
        final double GROUND_PROBE = 0.5;
        final double WALL_PROBE = 0.3;

        // Check walls first
        double[][] wallDirs = {{1,0,0}, {-1,0,0}, {0,0,1}, {0,0,-1}};

        for (double[] dir : wallDirs) {
            tmpProbeVec.assign(dir[0] * WALL_PROBE, 0, dir[2] * WALL_PROBE);
            tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
            CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
            if (collision != null && collision.collisionStart < 0.7 && canClimbSurface(collision)) {
                onSurface = true;
                surfaceNormal.assign(collision.collisionNormal);
                wallStickyTicks = WALL_STICKY_DURATION;
                return true;
            }
        }

        // Check ground
        tmpProbeVec.assign(0, -GROUND_PROBE, 0);
        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
        CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                tmpCollisionResult, componentAccessor);
        BlockCollisionData groundCollision = tmpCollisionResult.getFirstBlockCollision();

        if (groundCollision != null && groundCollision.collisionStart < 0.5 && canClimbSurface(groundCollision)) {
            onSurface = true;
            surfaceNormal.assign(0, 1, 0);
            wallStickyTicks = 0;
            return true;
        }

        // Check ceiling
        tmpProbeVec.assign(0, GROUND_PROBE, 0);
        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
        CollisionModule.findCollisions(collisionBoundingBox, position, tmpProbeVec,
                tmpCollisionResult, componentAccessor);
        BlockCollisionData ceilingCollision = tmpCollisionResult.getFirstBlockCollision();

        if (ceilingCollision != null && ceilingCollision.collisionStart < 0.4 && canClimbSurface(ceilingCollision)) {
            onSurface = true;
            surfaceNormal.assign(0, -1, 0);
            return true;
        }

        return false;
    }

    protected boolean canClimbSurface(BlockCollisionData collision) {
        if (collision == null) return false;
        if (collision.blockMaterial != BlockMaterial.Solid) return false;
        if (collision.willDamage && isAvoidingBlockDamage()) return false;
        return true;
    }

    // CRITICAL: probeMove for A* pathfinding - must return valid distances for the pathfinder
    // For wall climbing, we need to handle vertical movement specially - we can only go up/down
    // if there's a wall adjacent to climb on
    @Override
    public double probeMove(@Nonnull Ref<EntityStore> ref, @Nonnull ProbeMoveData probeMoveData,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {

        boolean saveSegments = probeMoveData.startProbing();
        Vector3d probePos = probeMoveData.probePosition;
        Vector3d probeDir = probeMoveData.probeDirection;
        Vector3d initialPos = probeMoveData.initialPosition;
        Vector3d targetPos = probeMoveData.targetPosition;
        Vector3d componentSel = probeMoveData.directionComponentSelector;

        if (!isValidVector(probeDir) || !isValidVector(initialPos)) {
            probePos.assign(initialPos);
            return 0;
        }

        double totalDist = probeDir.length();
        if (totalDist < 0.0001) {
            probePos.assign(initialPos);
            return 0;
        }

        // Use full 3D component selector for climbing
        componentSel.assign(1.0, 1.0, 1.0);

        // Normalize direction
        double dirX = probeDir.x / totalDist;
        double dirY = probeDir.y / totalDist;
        double dirZ = probeDir.z / totalDist;

        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS,
                probeMoveData.isRelaxedMoveConstraints ? WALKING_MATERIALS_RELAXED : WALKING_MATERIALS);

        if (saveSegments) {
            probeMoveData.addStartSegment(initialPos, true);
        }

        probePos.assign(initialPos);

        // Check if this is primarily a vertical probe (climbing up/down)
        boolean isVerticalProbe = Math.abs(dirY) > 0.7;
        boolean isUpwardProbe = dirY > 0.5;

        if (isVerticalProbe) {
            // For vertical movement, we need an adjacent wall to climb
            // Check if there's a wall in any horizontal direction
            boolean hasAdjacentWall = false;
            Vector3d wallNormal = new Vector3d();

            // Check all 4 horizontal directions for a wall
            double[][] horizontalDirs = {{1,0,0}, {-1,0,0}, {0,0,1}, {0,0,-1}};
            for (double[] hDir : horizontalDirs) {
                tmpProbeVec.assign(hDir[0], hDir[1], hDir[2]).scale(1.0);

                tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
                CollisionModule.findCollisions(collisionBoundingBox, initialPos, tmpProbeVec,
                        tmpCollisionResult, componentAccessor);

                BlockCollisionData wallCollision = tmpCollisionResult.getFirstBlockCollision();
                if (wallCollision != null && wallCollision.collisionStart < 0.8 && canClimbSurface(wallCollision)) {
                    hasAdjacentWall = true;
                    wallNormal.assign(wallCollision.collisionNormal);
                    break;
                }
            }

            if (!hasAdjacentWall) {
                // No wall to climb - can't move vertically
                // But we CAN move horizontally toward a wall
                if (saveSegments) {
                    probeMoveData.addBlockedDropSegment(probePos, 0);
                }
                return 0;
            }

            // We have a wall - we can climb vertically along it
            // Move in the vertical direction while staying against the wall
            double climbDist = totalDist;

            // Check for obstacles in the climb direction
            tmpProbeVec.assign(0, dirY * climbDist, 0);

            boolean oldDamage = tmpCollisionResult.setDamageBlocking(probeMoveData.isAvoidingBlockDamage);
            CollisionModule.findCollisions(collisionBoundingBox, probePos, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);
            tmpCollisionResult.setDamageBlocking(oldDamage);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();

            if (collision != null) {
                // Hit something while climbing
                climbDist = collision.collisionStart * climbDist;
                probePos.y += dirY * climbDist;

                if (saveSegments) {
                    probeMoveData.addClimbSegment(probePos, climbDist, collision.blockId);
                }
            } else {
                // Full climb distance
                probePos.y += dirY * climbDist;

                // Verify we're still next to the wall at the destination
                boolean stillOnWall = false;
                for (double[] hDir : horizontalDirs) {
                    tmpProbeVec.assign(hDir[0], hDir[1], hDir[2]).scale(1.0);

                    tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
                    CollisionModule.findCollisions(collisionBoundingBox, probePos, tmpProbeVec,
                            tmpCollisionResult, componentAccessor);

                    BlockCollisionData wallCheck = tmpCollisionResult.getFirstBlockCollision();
                    if (wallCheck != null && wallCheck.collisionStart < 0.8 && canClimbSurface(wallCheck)) {
                        stillOnWall = true;
                        break;
                    }
                }

                if (!stillOnWall) {
                    // We'd leave the wall - limit the climb
                    probePos.assign(initialPos);
                    if (saveSegments) {
                        probeMoveData.addBlockedDropSegment(probePos, 0);
                    }
                    return 0;
                }

                if (saveSegments) {
                    probeMoveData.addClimbSegment(probePos, climbDist, 0);
                }
            }

            double distance = Math.abs(probePos.y - initialPos.y);
            if (saveSegments) {
                probeMoveData.addEndSegment(probePos, true, distance);
            }
            return distance;

        } else {
            // Horizontal or diagonal movement - use standard probing
            tmpProbeVec.assign(probeDir);

            boolean oldDamage = tmpCollisionResult.setDamageBlocking(probeMoveData.isAvoidingBlockDamage);
            CollisionModule.findCollisions(collisionBoundingBox, probePos, tmpProbeVec,
                    tmpCollisionResult, componentAccessor);
            tmpCollisionResult.setDamageBlocking(oldDamage);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();

            if (collision == null) {
                // No collision - can move full distance
                probePos.add(tmpProbeVec);

                // Check if we need to drop down
                double dropDist = checkDropDistance(probePos, componentAccessor);
                if (dropDist > 0.01 && dropDist < 10.0) {
                    probePos.y -= dropDist;
                    if (saveSegments) {
                        probeMoveData.addDropSegment(probePos, waypointDistance(initialPos, probePos));
                    }
                } else if (dropDist >= 10.0) {
                    // Too far to drop
                    probePos.assign(initialPos);
                    if (saveSegments) {
                        probeMoveData.addBlockedDropSegment(probePos, 0);
                    }
                    return 0;
                }

                double distance = waypointDistance(initialPos, probePos);
                if (saveSegments) {
                    probeMoveData.addMoveSegment(probePos, true, distance);
                    probeMoveData.addEndSegment(probePos, true, distance);
                }
                return distance;
            } else {
                // Hit something
                probePos.assign(collision.collisionPoint);
                double distance = waypointDistance(initialPos, probePos);

                if (canClimbSurface(collision)) {
                    // Hit a climbable wall - this is valid, we can transition to climbing
                    if (saveSegments) {
                        probeMoveData.addHitWallSegment(probePos, true, distance, collision.collisionNormal, collision.blockId);
                        probeMoveData.addEndSegment(probePos, true, distance);
                    }
                    return distance;
                } else {
                    // Non-climbable surface
                    if (saveSegments) {
                        probeMoveData.addHitWallSegment(probePos, false, distance, collision.collisionNormal, collision.blockId);
                        probeMoveData.changeSegmentToBlockedWall();
                    }
                    return distance;
                }
            }
        }
    }

    protected boolean checkForSurface(Vector3d pos, ComponentAccessor<EntityStore> componentAccessor) {
        // Check all 6 directions for nearby surfaces
        for (ClimbDirection dir : ClimbDirection.values()) {
            tmpProbePos.assign(dir.getNormal()).scale(surfaceProbeDistance);

            tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
            CollisionModule.findCollisions(collisionBoundingBox, pos, tmpProbePos,
                    tmpCollisionResult, componentAccessor);

            BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
            if (collision != null && collision.collisionStart < 0.8 && canClimbSurface(collision)) {
                return true;
            }
        }
        return false;
    }

    protected double checkDropDistance(Vector3d pos, ComponentAccessor<EntityStore> componentAccessor) {
        tmpProbePos.assign(0, -20, 0); // Probe down up to 20 blocks

        tmpCollisionResult.setCollisionByMaterial(COLLISION_MATERIALS, WALKING_MATERIALS);
        CollisionModule.findCollisions(collisionBoundingBox, pos, tmpProbePos,
                tmpCollisionResult, componentAccessor);

        BlockCollisionData collision = tmpCollisionResult.getFirstBlockCollision();
        if (collision != null) {
            return collision.collisionStart * 20.0;
        }
        return 20.0;
    }

    @Override
    public double getCurrentMaxBodyRotationSpeed() {
        return maxRotationSpeed * effectHorizontalSpeedMultiplier * (Math.PI / 180.0);
    }

    // Use 3D distance calculations
    @Override
    public double waypointDistance(@Nonnull Vector3d p, @Nonnull Vector3d q) {
        return p.distanceTo(q);
    }

    @Override
    public double waypointDistanceSquared(@Nonnull Vector3d p, @Nonnull Vector3d q) {
        return p.distanceSquaredTo(q);
    }

    private boolean isValidVector(Vector3d v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    // ==================== BUILDER ====================

    public static class BuilderMotionControllerClimb extends BuilderMotionControllerBase {
        protected double climbSpeed = 6.0;
        protected double maxVerticalSpeed = 15.0;
        protected double acceleration = 10.0;
        protected double maxRotationSpeed = 180.0;
        protected double gravity = 10.0;
        protected double surfaceProbeDistance = 0.5;

        @Override
        public Class<? extends MotionController> getClassType() {
            return MotionControllerClimb.class;
        }

        public double getClimbSpeed() { return climbSpeed; }
        public double getMaxVerticalSpeed() { return maxVerticalSpeed; }
        public double getAcceleration() { return acceleration; }
        public double getMaxRotationSpeed() { return maxRotationSpeed; }
        public double getGravity() { return gravity; }
        public double getSurfaceProbeDistance() { return surfaceProbeDistance; }

        @Nonnull
        public BuilderMotionControllerClimb readConfig(@Nonnull JsonElement data) {
            // Read our custom fields - parent's readCommonConfig is called automatically by the framework
            this.getDouble(data, "ClimbSpeed", v -> this.climbSpeed = v, 6.0, null,
                    BuilderDescriptorState.Stable, "Climbing speed", null);
            this.getDouble(data, "MaxVerticalSpeed", v -> this.maxVerticalSpeed = v, 15.0, null,
                    BuilderDescriptorState.Stable, "Maximum vertical speed", null);
            this.getDouble(data, "Acceleration", v -> this.acceleration = v, 10.0, null,
                    BuilderDescriptorState.Stable, "Acceleration", null);
            this.getDouble(data, "MaxRotationSpeed", v -> this.maxRotationSpeed = v, 180.0, null,
                    BuilderDescriptorState.Stable, "Maximum rotation speed in degrees", null);
            this.getDouble(data, "Gravity", v -> this.gravity = v, 10.0, null,
                    BuilderDescriptorState.Stable, "Gravity", null);
            this.getDouble(data, "SurfaceProbeDistance", v -> this.surfaceProbeDistance = v, 0.5, null,
                    BuilderDescriptorState.Stable, "Distance to probe for surfaces", null);
            // CRITICAL: Set maxHorizontalSpeed - the parent class uses this through a DoubleHolder
            this.getDouble(data, "MaxHorizontalSpeed", this.maxHorizontalSpeed, 8.0, null,
                    BuilderDescriptorState.Stable, "Maximum horizontal speed", null);
            return this;
        }

        @Override
        @Nonnull
        public MotionControllerClimb build(@Nonnull BuilderSupport builderSupport) {
            return new MotionControllerClimb(builderSupport, this);
        }

        @Override
        public Class<MotionController> category() {
            return MotionController.class;
        }

        @Override
        public String getShortDescription() {
            return "Wall climbing motion controller for spiders";
        }

        @Override
        public String getLongDescription() {
            return "Motion controller enabling NPCs to climb walls and ceilings";
        }

        @Override
        public BuilderDescriptorState getBuilderDescriptorState() {
            return BuilderDescriptorState.Stable;
        }

        @Override
        public SpawnTestResult canSpawn(@Nonnull SpawningContext ctx) {
            return SpawnTestResult.TEST_OK;
        }
    }
}

