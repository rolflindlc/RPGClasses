package io.github.rpgclasses.content;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * Clon del jugador. Base de la Copia del Slime Mitótico y del cuerpo que reza del Intercesor (huye de los enemigos y
 * desaparece en humo cuando su dueño deja de estar en sigilo, si el dueño se va o pasado un tiempo máximo).
 *
 * <p>Con {@link #configure} es el <b>Doble de Sombras</b> del Ilusionista (adenda de subclases del 29-11-2026, 2.1):
 * sigue corriendo hacia donde ibas y repite tu último ataque al aire; dura unos segundos aunque salgas del sigilo o hasta
 * que lo rompan (un golpe de jugador o dos de mob). Al romperse estalla en humo que ciega a los enemigos cercanos y su
 * dueño pierde parte de la barra de Sigilo. El intercambio de sitio está en {@code content.rogue.ShadowDouble}.
 */
public class DecoyEntity extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(DecoyEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    /** Escala del dueño (tamaño racial: Orco, Enano, Goblin) para que el clon mida lo mismo que él. */
    private static final EntityDataAccessor<Float> SCALE =
            SynchedEntityData.defineId(DecoyEntity.class, EntityDataSerializers.FLOAT);
    private static final int MAX_LIFETIME_TICKS = 20 * 60;
    /** Cada cuántos ticks da un salto mientras huye (como un jugador corriendo y saltando). */
    private static final int HOP_PERIOD_TICKS = 11;
    private int hopCooldown;
    // Doble de Sombras (solo si se configura al aparecer).
    private boolean shadow;
    private int lifetime = MAX_LIFETIME_TICKS, mobHits = 2, playerHits = 1, swingTicks = 20, hitsTaken;
    private float blindSeconds = 3, blindRadius = 3, stealthLoss = 0.4f;
    private net.minecraft.world.phys.Vec3 runDir = net.minecraft.world.phys.Vec3.ZERO;
    /** Ya se ha cambiado el sitio con él (una vez por doble). */
    /** Doble de Sombras: enemigos que ya recibieron su crítico asegurado (solo el primer golpe a cada perseguidor). */
    public final java.util.Set<Integer> backstabbed = new java.util.HashSet<>();
    public boolean swapped;

    public DecoyEntity(EntityType<? extends DecoyEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(SCALE, 1.0f);
    }

    /** Mismo tamaño que el jugador: 0,6 × 1,8 por la escala de su raza. */
    public void setScale(float scale) {
        entityData.set(SCALE, scale);
        refreshDimensions();
    }

    public float getScale() {
        return entityData.get(SCALE);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SCALE.equals(key)) refreshDimensions();
    }

    @Override
    public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
        return super.getDimensions(pose).scale(getScale());
    }

    @Override
    protected float getStandingEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dimensions) {
        return 1.62f * getScale();
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Monster.class, 14.0f, 1.2, 1.6));
        goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 1.0));
    }

    /** Lo convierte en Doble de Sombras (valores de la mecánica shadow_double del dueño). */
    public void configure(int lifetimeTicks, int mobHits, int playerHits, int swingTicks, float blindSeconds, float blindRadius,
                          float stealthLoss, net.minecraft.world.phys.Vec3 runDir) {
        this.shadow = true;
        this.lifetime = lifetimeTicks;
        this.mobHits = Math.max(1, mobHits);
        this.playerHits = Math.max(1, playerHits);
        this.swingTicks = Math.max(5, swingTicks);
        this.blindSeconds = blindSeconds;
        this.blindRadius = blindRadius;
        this.stealthLoss = stealthLoss;
        net.minecraft.world.phys.Vec3 flat = runDir.multiply(1, 0, 1);
        this.runDir = flat.lengthSqr() < 1.0E-4 ? net.minecraft.world.phys.Vec3.ZERO : flat.normalize();
        // Sin huir ni pasear: solo flota en el agua y corre en línea recta.
        goalSelector.getAvailableGoals().removeIf(g -> !(g.getGoal() instanceof FloatGoal));
    }

    public boolean isShadowDouble() {
        return shadow;
    }

    public void setOwner(UUID owner) {
        entityData.set(OWNER, Optional.ofNullable(owner));
    }

    public Optional<UUID> getOwnerUuid() {
        return entityData.get(OWNER);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        ServerPlayer owner = getOwnerUuid().map(id -> level().getServer().getPlayerList().getPlayer(id)).orElse(null);
        if (shadow) {
            if (owner == null || owner.level() != level() || tickCount > lifetime) {
                vanish();
                return;
            }
            run();
            if (tickCount % swingTicks == 0) swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
            return;
        }
        hop();
        if (shouldVanish(owner)) vanish();
    }

    /** Doble de Sombras: sigue corriendo hacia donde iba su dueño, saltando como un jugador (quieto si él lo estaba). */
    private void run() {
        if (runDir == net.minecraft.world.phys.Vec3.ZERO) return;
        getMoveControl().setWantedPosition(getX() + runDir.x * 4, getY(), getZ() + runDir.z * 4, 1.4);
        setSprinting(true);
        if (hopCooldown > 0) hopCooldown--;
        if ((horizontalCollision || hopCooldown == 0) && onGround()) {
            getJumpControl().jump();
            hopCooldown = HOP_PERIOD_TICKS;
        }
    }

    /** Doble roto: humo que ciega a los enemigos cercanos y el dueño pierde parte de su Sigilo. */
    private void shatter() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.0, getZ(), 40, 0.8, 0.8, 0.8, 0.02);
            server.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.6f);
            ServerPlayer owner = getOwnerUuid().map(id -> server.getServer().getPlayerList().getPlayer(id)).orElse(null);
            if (owner != null) {
                for (net.minecraft.world.entity.LivingEntity e : server.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                        getBoundingBox().inflate(blindRadius), e -> Hostility.hostile(owner, e))) {
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS,
                            Math.round(blindSeconds * 20), 0));
                    if (e instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == this) mob.setTarget(null);
                }
                RogueAbilities.loseBar(owner, stealthLoss);
            }
        }
        discard();
    }

    /** El Señuelo desaparece si su dueño se va, deja el sigilo o pasa el tiempo máximo (las subclases lo cambian). */
    protected boolean shouldVanish(ServerPlayer owner) {
        return owner == null || tickCount > MAX_LIFETIME_TICKS || !RogueAbilities.isStealthed(owner);
    }

    /** Enemigos de los que huye (los mobs hostiles; las subclases añaden más). */
    protected boolean fleesFrom(net.minecraft.world.entity.LivingEntity e) {
        return e instanceof Monster && e.isAlive();
    }

    /**
     * Huye saltando como un jugador: mientras hay un enemigo cerca y el clon avanza, corre ("sprint") y da un salto
     * cada pocos ticks; si no, anda con normalidad. El salto sobre desniveles lo hace además el control de movimiento.
     */
    private void hop() {
        boolean fleeing = !level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, getBoundingBox().inflate(14.0),
                e -> e != this && fleesFrom(e)).isEmpty();
        boolean moving = getDeltaMovement().horizontalDistanceSqr() > 0.0004;
        setSprinting(fleeing && moving);
        if (hopCooldown > 0) hopCooldown--;
        if (fleeing && moving && onGround() && hopCooldown == 0) {
            getJumpControl().jump();
            hopCooldown = HOP_PERIOD_TICKS;
        }
    }

    /** Desaparece en una nube de humo. */
    public void vanish() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF, getX(), getY() + 1.0, getZ(), 20, 0.3, 0.5, 0.3, 0.02);
        }
        discard();
    }

    @Override
    public void die(DamageSource source) {
        if (shadow) {
            shatter();
            return;
        }
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF, getX(), getY() + 1.0, getZ(), 20, 0.3, 0.5, 0.3, 0.02);
        }
        discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // El dueño no puede romper su propio clon.
        if (source.getEntity() != null && getOwnerUuid().filter(id -> id.equals(source.getEntity().getUUID())).isPresent()) return false;
        if (shadow && !level().isClientSide && !isRemoved()) {
            if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                vanish();
                return true;
            }
            if (source.getEntity() == null) return false; // solo lo rompen los golpes de alguien
            hitsTaken++;
            hurtTime = 10;
            level().broadcastDamageEvent(this, source);
            boolean player = source.getEntity() instanceof net.minecraft.world.entity.player.Player;
            if (hitsTaken >= (player ? playerHits : mobHits)) shatter();
            return true;
        }
        return super.hurt(source, amount);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
    }

    /** Un clon no se guarda: al recargar el mundo desaparece. */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
