package com.github.jarva.arsadditions.common.entity;

import com.github.jarva.arsadditions.mixin.LivingEntityAccessor;
import com.github.jarva.arsadditions.setup.registry.AddonEntityRegistry;
import com.github.jarva.arsadditions.setup.registry.AddonItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Optional;
import java.util.UUID;

public class MagicCarpetEntity extends VehicleEntity implements GeoEntity {
    private static final String DRIVER_UUID_TAG = "DriverUUID";
    private static final EntityDataAccessor<Optional<UUID>> DATA_DRIVER_UUID = SynchedEntityData.defineId(MagicCarpetEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final int MAX_PASSENGERS = 2;
    private static final float FRONT_PASSENGER_OFFSET = 0.2F;
    private static final float BACK_PASSENGER_OFFSET = -0.6F;
    private static final double PASSENGER_HEIGHT_OFFSET = 0.08D;
    private static final double DISMOUNT_TOP_OFFSET = 0.08D;
    private static final double HITBOX_HALF_WIDTH = 12.0D / 16.0D;
    private static final double HITBOX_HALF_LENGTH = 16.0D / 16.0D;
    private static final double HITBOX_HEIGHT = 1.0D / 16.0D;
    private static final double HITBOX_Z_OFFSET = -1.0D / 16.0D;
    private static final double HITBOX_ROTATION_CLEARANCE = 1.0D / 16.0D;

    private static final double MAX_HORIZONTAL_SPEED = 0.90D;
    private static final double MAX_VERTICAL_SPEED = 0.30D;
    private static final double HORIZONTAL_ACCELERATION = 0.045D;
    private static final double VERTICAL_ACCELERATION = 0.05D;
    private static final float LOOK_PITCH_DEAD_ZONE = 10.0F;
    private static final float LOOK_PITCH_FORWARD_FADE_START = 60.0F;
    private static final float LOOK_PITCH_FULL_INPUT = 80.0F;
    private static final int DESCEND_HOLD_TICKS = 5;
    private static final double RIDDEN_DRAG = 0.96D;
    private static final double VERTICAL_DRAG = 0.85D;
    private static final double IDLE_DRAG = 0.8D;
    private static final double IDLE_VERTICAL_DRAG = 0.65D;
    private static final RawAnimation IDLE_ANIMATION = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation MOVE_ANIMATION = RawAnimation.begin().thenLoop("move");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private double lerpYRot;
    private double lerpXRot;
    private Direction hitboxFacing = Direction.NORTH;
    private int descendHoldTicks;

    public MagicCarpetEntity(EntityType<? extends MagicCarpetEntity> entityType, Level level) {
        super(entityType, level);
        this.blocksBuilding = true;
        this.setNoGravity(true);
        this.hitboxFacing = Direction.fromYRot((double) this.getYRot());
    }

    public MagicCarpetEntity(Level level, double x, double y, double z, float yaw) {
        this(AddonEntityRegistry.MAGIC_CARPET_ENTITY.get(), level);
        this.setYRot(yaw);
        this.yRotO = yaw;
        this.hitboxFacing = Direction.fromYRot(yaw);
        this.setPos(x, y, z);
        this.xo = x;
        this.yo = y;
        this.zo = z;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 2, this::animationPredicate));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_DRIVER_UUID, Optional.empty());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(DATA_DRIVER_UUID, compound.hasUUID(DRIVER_UUID_TAG) ? Optional.of(compound.getUUID(DRIVER_UUID_TAG)) : Optional.empty());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        this.entityData.get(DATA_DRIVER_UUID).ifPresent(driver -> compound.putUUID(DRIVER_UUID_TAG, driver));
    }

    @Override
    public void tick() {
        super.tick();
        int hurtTime = this.getHurtTime();
        if (hurtTime > 0) {
            this.setHurtTime(hurtTime - 1);
        }
        float damage = this.getDamage();
        if (damage > 0.0F) {
            this.setDamage(Math.max(0.0F, damage - 1.0F));
        }

        this.setNoGravity(true);
        this.tickLerp();
        if (this.isControlledByLocalInstance()) {
            LivingEntity controller = this.getControllingPassenger();
            if (controller != null) {
                this.applyControlledMovement(controller);
            } else {
                this.applyIdleMovement();
            }

            this.move(MoverType.SELF, this.getDeltaMovement());
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }

        this.updateHitboxFacingSafely();
        this.checkInsideBlocks();
    }

    private void tickLerp() {
        if (this.isControlledByLocalInstance()) {
            this.lerpSteps = 0;
            this.syncPacketPositionCodec(this.getX(), this.getY(), this.getZ());
        }

        if (this.lerpSteps > 0) {
            this.lerpPositionAndRotationStep(this.lerpSteps, this.lerpX, this.lerpY, this.lerpZ, this.lerpYRot, this.lerpXRot);
            this.lerpSteps--;
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = (double) yRot;
        this.lerpXRot = (double) xRot;
        this.lerpSteps = 10;
    }

    @Override
    public double lerpTargetX() {
        return this.lerpSteps > 0 ? this.lerpX : this.getX();
    }

    @Override
    public double lerpTargetY() {
        return this.lerpSteps > 0 ? this.lerpY : this.getY();
    }

    @Override
    public double lerpTargetZ() {
        return this.lerpSteps > 0 ? this.lerpZ : this.getZ();
    }

    @Override
    public float lerpTargetXRot() {
        return this.lerpSteps > 0 ? (float) this.lerpXRot : this.getXRot();
    }

    @Override
    public float lerpTargetYRot() {
        return this.lerpSteps > 0 ? (float) this.lerpYRot : this.getYRot();
    }

    private void applyControlledMovement(LivingEntity controller) {
        if (!(controller instanceof Player player)) {
            this.applyIdleMovement();
            return;
        }

        float previousYaw = this.getYRot();
        float previousPitch = this.getXRot();
        this.setXRot(player.getXRot() * 0.5F);
        this.setYRot(player.getYRot());
        this.xRotO = previousPitch;
        this.yRotO = previousYaw;
        this.descendHoldTicks = player.isShiftKeyDown() ? Math.min(this.descendHoldTicks + 1, DESCEND_HOLD_TICKS) : 0;

        Vec3 riddenInput = this.getRiddenInput(player);
        Vec3 horizontalIntent = new Vec3(riddenInput.x, 0.0D, riddenInput.z);

        if (horizontalIntent.lengthSqr() > 1.0D) {
            horizontalIntent = horizontalIntent.normalize();
        }

        double verticalIntent = this.getVerticalIntent(player, horizontalIntent);
        float pitchMagnitude = Math.abs(player.getXRot());
        float forwardFade = Mth.clamp((pitchMagnitude - LOOK_PITCH_FORWARD_FADE_START) / (LOOK_PITCH_FULL_INPUT - LOOK_PITCH_FORWARD_FADE_START), 0.0F, 1.0F);
        horizontalIntent = new Vec3(horizontalIntent.x, 0.0D, horizontalIntent.z * (1.0F - forwardFade));
        Vec3 worldIntent = this.toWorldIntent(horizontalIntent, player.getYRot());

        Vec3 velocity = this.getDeltaMovement();
        if (forwardFade > 0.0F) {
            Vec3 forward = this.toWorldIntent(new Vec3(0.0D, 0.0D, 1.0D), player.getYRot());
            velocity = velocity.subtract(forward.scale(velocity.dot(forward) * forwardFade));
        }
        velocity = velocity.add(worldIntent.scale(HORIZONTAL_ACCELERATION));
        velocity = new Vec3(velocity.x, velocity.y + verticalIntent * VERTICAL_ACCELERATION, velocity.z);

        if (horizontalIntent.lengthSqr() < 1.0E-4D) {
            velocity = new Vec3(velocity.x * 0.75D, velocity.y, velocity.z * 0.75D);
        }

        velocity = this.clampVelocity(velocity);
        this.setDeltaMovement(velocity.multiply(RIDDEN_DRAG, VERTICAL_DRAG, RIDDEN_DRAG));
    }

    private double getVerticalIntent(Player player, Vec3 horizontalIntent) {
        if (this.isRiderJumping(player)) {
            return 1.0D;
        }
        if (this.descendHoldTicks >= DESCEND_HOLD_TICKS) {
            return -1.0D;
        }
        double forwardBackIntent = Math.abs(horizontalIntent.z);
        float pitch = player.getXRot();
        float pitchMagnitude = Math.abs(pitch);
        if (forwardBackIntent <= 0.01D || pitchMagnitude <= LOOK_PITCH_DEAD_ZONE) {
            return 0.0D;
        }

        float pitchProgress = Mth.clamp((pitchMagnitude - LOOK_PITCH_DEAD_ZONE) / (LOOK_PITCH_FULL_INPUT - LOOK_PITCH_DEAD_ZONE), 0.0F, 1.0F);
        float lookStrength = Mth.sin(pitchProgress * Mth.HALF_PI);
        return Math.copySign(lookStrength * forwardBackIntent, -pitch);
    }

    private boolean isRiderJumping(LivingEntity rider) {
        return rider instanceof LivingEntityAccessor accessor && accessor.ars_additions$isJumping();
    }

    private void applyIdleMovement() {
        float previousPitch = this.getXRot();
        this.setXRot(Mth.lerp(0.2F, this.getXRot(), 0.0F));
        this.xRotO = previousPitch;

        Vec3 velocity = this.getDeltaMovement().multiply(IDLE_DRAG, IDLE_VERTICAL_DRAG, IDLE_DRAG);
        if (velocity.lengthSqr() < 1.0E-4D) {
            velocity = Vec3.ZERO;
        }
        this.setDeltaMovement(velocity);
    }

    private Vec3 clampVelocity(Vec3 velocity) {
        Vec3 horizontal = new Vec3(velocity.x, 0.0D, velocity.z);
        double horizontalSpeed = horizontal.length();
        if (horizontalSpeed > MAX_HORIZONTAL_SPEED) {
            double scale = MAX_HORIZONTAL_SPEED / horizontalSpeed;
            velocity = new Vec3(velocity.x * scale, velocity.y, velocity.z * scale);
        }
        return new Vec3(velocity.x, Mth.clamp(velocity.y, -MAX_VERTICAL_SPEED, MAX_VERTICAL_SPEED), velocity.z);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        InteractionResult result = super.interact(player, hand);
        if (result != InteractionResult.PASS) {
            return result;
        }
        if (player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }

        if (!this.level().isClientSide) {
            boolean driverSeatFree = this.getControllingPassenger() == null;
            if (!player.startRiding(this)) {
                return InteractionResult.PASS;
            }
            if (driverSeatFree) {
                this.entityData.set(DATA_DRIVER_UUID, Optional.of(player.getUUID()));
            }
            return InteractionResult.CONSUME;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
        this.resetFallDistance();
    }

    @Override
    public boolean isPickable() {
        return this.isAlive();
    }

    @Override
    public boolean canBeCollidedWith() {
        return this.isAlive();
    }

    @Override
    public boolean canCollideWith(Entity entity) {
        return (entity.canBeCollidedWith() || entity.isPushable()) && !this.isPassengerOfSameVehicle(entity);
    }

    @Override
    public boolean isPushable() {
        return this.isAlive();
    }

    @Override
    public boolean canSprint() {
        return false;
    }

    @Override
    public void push(Entity entity) {
        if (!this.hasPassenger(entity)) {
            if (entity instanceof MagicCarpetEntity) {
                if (entity.getBoundingBox().minY < this.getBoundingBox().maxY) {
                    super.push(entity);
                }
            } else if (entity.getBoundingBox().minY <= this.getBoundingBox().minY) {
                super.push(entity);
            }
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        boolean wasDriver = passenger == this.getControllingPassenger();
        super.removePassenger(passenger);
        if (wasDriver) {
            this.descendHoldTicks = 0;
            if (!this.level().isClientSide) {
                this.entityData.set(DATA_DRIVER_UUID, Optional.empty());
            }
        }
        if (!this.isVehicle()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.lerpSteps = 0;
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return passenger instanceof Player && this.getPassengers().size() < MAX_PASSENGERS;
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        UUID driver = this.entityData.get(DATA_DRIVER_UUID).orElse(null);
        if (driver != null) {
            for (Entity passenger : this.getPassengers()) {
                if (passenger instanceof Player player && driver.equals(player.getUUID())) {
                    return player;
                }
            }
        }
        return null;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        float zOffset = this.getPassengerSeatOffset(passenger);
        double yOffset = (double) (dimensions.height() / 3.0F) + PASSENGER_HEIGHT_OFFSET;
        return new Vec3(0.0D, yOffset, (double) zOffset).yRot(-this.getYRot() * Mth.DEG_TO_RAD);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction callback) {
        super.positionRider(passenger, callback);
        if (passenger instanceof LivingEntity livingEntity) {
            livingEntity.yBodyRot = this.getYRot();
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity livingEntity) {
        AABB bounds = this.getBoundingBox();
        double y = bounds.maxY + DISMOUNT_TOP_OFFSET;
        Vec3 topCenter = new Vec3(this.getX(), y, this.getZ());
        this.stabilizeDismount(livingEntity);
        if (this.tryDismountAt(livingEntity, topCenter)) {
            return topCenter;
        }

        double clearance = livingEntity.getBbWidth() / 2.0D + DISMOUNT_TOP_OFFSET;
        Vec3 center = bounds.getCenter();
        Vec3[] sideExits = {
                new Vec3(bounds.minX - clearance, y, center.z),
                new Vec3(bounds.maxX + clearance, y, center.z),
                new Vec3(center.x, y, bounds.minZ - clearance),
                new Vec3(center.x, y, bounds.maxZ + clearance)
        };
        for (Vec3 exit : sideExits) {
            if (this.tryDismountAt(livingEntity, exit)) {
                return exit;
            }
        }

        return livingEntity.position();
    }

    private boolean tryDismountAt(LivingEntity livingEntity, Vec3 position) {
        for (Pose pose : livingEntity.getDismountPoses()) {
            if (DismountHelper.canDismountTo(this.level(), position, livingEntity, pose)) {
                livingEntity.setPose(pose);
                return true;
            }
        }
        return false;
    }

    private void stabilizeDismount(LivingEntity livingEntity) {
        Vec3 motion = livingEntity.getDeltaMovement();
        livingEntity.setDeltaMovement(motion.x, 0.0D, motion.z);
        livingEntity.resetFallDistance();
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(AddonItemRegistry.MAGIC_CARPET.get());
    }

    @Override
    protected AABB makeBoundingBox() {
        Direction facing = this.hitboxFacing;
        if (facing == null) {
            facing = Direction.fromYRot((double) this.getYRot());
            if (facing == null) {
                facing = Direction.NORTH;
            }
        }
        return this.makeBoundingBoxForFacing(facing);
    }

    private AABB makeBoundingBoxForFacing(Direction facing) {
        float yawRadians = facing.toYRot() * Mth.DEG_TO_RAD;
        double sinYaw = Mth.sin(yawRadians);
        double cosYaw = Mth.cos(yawRadians);
        double centerX = this.getX() - HITBOX_Z_OFFSET * sinYaw;
        double centerZ = this.getZ() + HITBOX_Z_OFFSET * cosYaw;
        double halfX = facing.getAxis() == Direction.Axis.X ? HITBOX_HALF_LENGTH : HITBOX_HALF_WIDTH;
        double halfZ = facing.getAxis() == Direction.Axis.X ? HITBOX_HALF_WIDTH : HITBOX_HALF_LENGTH;
        double minY = this.getY();
        return new AABB(centerX - halfX, minY, centerZ - halfZ, centerX + halfX, minY + HITBOX_HEIGHT, centerZ + halfZ);
    }

    private void updateHitboxFacingSafely() {
        Direction desiredFacing = Direction.fromYRot((double) this.getYRot());
        Direction currentFacing = this.hitboxFacing == null ? Direction.NORTH : this.hitboxFacing;
        if (desiredFacing == currentFacing) {
            return;
        }

        AABB targetBox = this.makeBoundingBoxForFacing(desiredFacing);
        AABB clearanceBox = targetBox.inflate(HITBOX_ROTATION_CLEARANCE, 0.0D, HITBOX_ROTATION_CLEARANCE);
        if (this.level().noBlockCollision(this, clearanceBox)) {
            this.hitboxFacing = desiredFacing;
            this.setBoundingBox(targetBox);
        }
    }

    @Override
    protected Item getDropItem() {
        return AddonItemRegistry.MAGIC_CARPET.get();
    }
    private Vec3 toWorldIntent(Vec3 localIntent, float yawDegrees) {
        if (localIntent.lengthSqr() < 1.0E-7D) {
            return Vec3.ZERO;
        }

        float yawRadians = yawDegrees * Mth.DEG_TO_RAD;
        float sinYaw = Mth.sin(yawRadians);
        float cosYaw = Mth.cos(yawRadians);
        return new Vec3(
                localIntent.x * cosYaw - localIntent.z * sinYaw,
                0.0D,
                localIntent.z * cosYaw + localIntent.x * sinYaw
        );
    }

    private Vec3 getRiddenInput(Player rider) {
        float strafe = rider.xxa * 0.5F;
        float forward = rider.zza;
        if (forward <= 0.0F) {
            forward *= 0.25F;
        }
        return new Vec3(strafe, 0.0D, forward);
    }

    private float getPassengerSeatOffset(Entity passenger) {
        if (passenger == this.getControllingPassenger()) {
            return this.getPassengers().size() == 1 ? 0.0F : FRONT_PASSENGER_OFFSET;
        }
        return BACK_PASSENGER_OFFSET;
    }

    private PlayState animationPredicate(AnimationState<MagicCarpetEntity> state) {
        Vec3 velocity = this.getDeltaMovement();
        double dx = this.getX() - this.xo;
        double dy = this.getY() - this.yo;
        double dz = this.getZ() - this.zo;
        double horizontalMotion = Math.max(velocity.horizontalDistanceSqr(), dx * dx + dz * dz);
        double verticalMotion = Math.max(Math.abs(velocity.y), Math.abs(dy));
        if (horizontalMotion > 2.5E-3D || verticalMotion > 0.015D) {
            return state.setAndContinue(MOVE_ANIMATION);
        }
        return state.setAndContinue(IDLE_ANIMATION);
    }
}
