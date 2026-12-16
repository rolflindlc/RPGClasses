package io.github.rpgclasses.spin;

import io.github.rpgclasses.content.Hostility;
import io.github.rpgclasses.content.race.RaceTraits;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.SessionState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.simple.SimpleChannel;
import org.joml.Vector3f;

/**
 * Subclases del Maestro del Giro rehechas tras la prueba de juego (adenda de subclases del 29-11-2026, 6):
 * <ul>
 *   <li><b>Energía del Caballo</b> (id {@code spin_rider}): montado (o siendo Centauro), galopar carga la energía; llena,
 *       la siguiente bola sale como <i>Ball Breaker</i> (atraviesa a todos en línea, más daño y el doble de Giro). La
 *       montura va más rápida y no la empujan. A pie, las bolas hacen menos daño.</li>
 *   <li><b>Visión de Escaneo</b> (id {@code spin_scanner}): mientras cargas un lanzamiento ves a los enemigos a través de
 *       las paredes y sus puntos débiles; según dónde acierte la bola (pierna, brazo o cabeza) hace una cosa. Gasta
 *       Giro mientras escaneas.</li>
 *   <li><b>Hilos de Giro</b> (Trampero, en {@code spin_mine}): hilos entre minas cercanas, Giro por mina armada y
 *       detonación en cadena con el Giro Reverso.</li>
 * </ul>
 */
public final class SpinSubclasses {
    public static final String HORSE_ENERGY = "horse_energy";
    public static final String SCAN = "scan_vision";
    private static final UUID MOUNT_SPEED = UUID.fromString("1c8e4a2f-7b3d-4f61-9a05-e2d7c4b8f390");
    private static final UUID MOUNT_KB = UUID.fromString("1c8e4a2f-7b3d-4f61-9a05-e2d7c4b8f391");
    private static final DustParticleOptions WEAK = new DustParticleOptions(new Vector3f(1.0f, 0.25f, 0.3f), 1.3f);
    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.65f, 0.3f, 0.95f), 0.7f);
    /** Zonas del cuerpo según la altura del impacto. */
    public static final int LEG = 0, ARM = 1, HEAD = 2;

    private static final class Rider {
        double energy;
        int mountId = -1;
    }

    private static final Map<UUID, Rider> RIDERS = SessionState.track(new HashMap<>());
    /** Hilos: último tic en que cada enemigo tocó un hilo de cada Trampero. */
    private static final Map<UUID, Map<Integer, Long>> THREAD_HITS = SessionState.track(new HashMap<>());
    /** Visión de Escaneo: último tic en que cada enemigo recibió la Debilidad del brazo de cada Escáner. */
    private static final Map<UUID, Map<Integer, Long>> ARM_HITS = SessionState.track(new HashMap<>());

    /** Instancia solo para el bus de eventos (SpinMaster.init). */
    public SpinSubclasses() {
    }

    // ------------------------------------------------------------------ Energía del Caballo

    public static boolean mounted(ServerPlayer p) {
        return p.getVehicle() instanceof LivingEntity || RaceTraits.isCentaur(p);
    }

    /** Energía llena: la consume y la bola que se lanza ahora es un Ball Breaker. */
    static boolean takeBreaker(ServerPlayer p) {
        Rider r = RIDERS.get(p.getUUID());
        if (r == null || r.energy < 1 || SpinMaster.mech(p, HORSE_ENERGY) == null) return false;
        r.energy = 0;
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.HORSE_GALLOP, SoundSource.PLAYERS, 1f, 0.7f);
        return true;
    }

    /** Daño extra (o menos) del impacto por la subclase: a pie, menos. */
    static double impactBonus(ServerPlayer owner) {
        ActiveMechanic m = SpinMaster.mech(owner, HORSE_ENERGY);
        return m != null && !mounted(owner) ? m.number("foot_penalty", -0.15) : 0;
    }

    private static void riderTick(ServerPlayer p, ActiveMechanic m) {
        Rider r = RIDERS.computeIfAbsent(p.getUUID(), k -> new Rider());
        boolean mounted = mounted(p);
        double speed = SpinState.speedFraction(p);
        double before = r.energy;
        if (!mounted || speed < 0.15) r.energy = 0;
        else if (speed >= m.number("speed_threshold", 0.70)) r.energy = Math.min(1, r.energy + 1 / (m.number("fill_seconds", 4) * 20));
        if (before < 1 && r.energy >= 1) {
            p.displayClientMessage(Component.translatable("message.rites_and_paths.spin.ball_breaker"), true);
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.HORSE_ANGRY, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        if (r.energy >= 1 && p.tickCount % 3 == 0) {
            p.serverLevel().sendParticles(ParticleTypes.FLAME, p.getX(), p.getY(0.6), p.getZ(), 2, 0.3, 0.2, 0.3, 0.01);
        }
        // La montura: más rápida y sin empujes.
        LivingEntity mount = p.getVehicle() instanceof LivingEntity l ? l : null;
        if (r.mountId != -1 && (mount == null || mount.getId() != r.mountId)) {
            if (p.level().getEntity(r.mountId) instanceof LivingEntity old) mountBuff(old, 0);
            r.mountId = -1;
        }
        if (mount != null) {
            mountBuff(mount, m.number("mount_speed", 0.15));
            r.mountId = mount.getId();
        }
    }

    private static void mountBuff(LivingEntity mount, double speed) {
        set(mount.getAttribute(Attributes.MOVEMENT_SPEED), MOUNT_SPEED, speed, AttributeModifier.Operation.MULTIPLY_BASE);
        set(mount.getAttribute(Attributes.KNOCKBACK_RESISTANCE), MOUNT_KB, speed > 0 ? 1 : 0, AttributeModifier.Operation.ADDITION);
    }

    private static void set(AttributeInstance inst, UUID id, double amount, AttributeModifier.Operation op) {
        if (inst == null) return;
        AttributeModifier old = inst.getModifier(id);
        if (old != null && Math.abs(old.getAmount() - amount) < 1.0E-6) return;
        if (old != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new AttributeModifier(id, "rites_and_paths:horse_energy", amount, op));
    }

    /** Impacto de un Ball Breaker: daño de un golpe (sin clavarse), el doble de Giro; la bola sigue su camino. */
    static void breakerHit(SphereEntity s, ServerPlayer owner, LivingEntity target, Vec3 at) {
        ActiveMechanic m = SpinMaster.mech(owner, HORSE_ENERGY);
        s.hitIds.add(target.getId());
        s.hitEnemy = true;
        s.lastImpact = at;
        SpinState.State st = SpinState.of(owner);
        boolean spinII = st.spin >= SpinMaster.g("threshold_2", 0.66);
        double total = SphereHits.impactDamage(s, owner, target, st, spinII) * s.upgradeTotal * (1 + s.extraTicks)
                * (1 + (m == null ? 0.5 : m.number("breaker_bonus", 0.5)));
        s.critDecided = SphereHits.decideCrit(s, owner, target);
        boolean crit = Boolean.TRUE.equals(s.critDecided);
        target.invulnerableTime = 0;
        target.hurt(SpinMaster.sphereSource(s.level(), s, owner), (float) total);
        s.critDecided = null;
        int gains = (int) Math.round(m == null ? 2 : m.number("breaker_spin", 2));
        for (int i = 0; i < gains; i++) SpinState.onImpact(owner, target, s.clawLevel, crit);
        ServerLevel level = (ServerLevel) s.level();
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.05);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 1.6f);
        SpinFxSender.onomatopoeia(level, at, SpinFxSender.WORD_DOGOON);
    }

    // ------------------------------------------------------------------ Visión de Escaneo

    /** Zona del cuerpo que tocó la bola: tercio inferior pierna, parte alta cabeza, el resto brazo. */
    static int zone(LivingEntity target, Vec3 at) {
        double f = (at.y - target.getY()) / Math.max(0.1, target.getBbHeight());
        return f < 0.35 ? LEG : f > 0.8 ? HEAD : ARM;
    }

    /** ¿El impacto es crítico por dar en la cabeza con la Visión de Escaneo? */
    static boolean headCrit(SphereEntity s, ServerPlayer owner, LivingEntity target) {
        return SpinMaster.mech(owner, SCAN) != null && s.lastImpact != null && zone(target, s.lastImpact) == HEAD;
    }

    /** Efecto del punto débil al empezar a girar en el objetivo. */
    static void weakPoint(ServerPlayer owner, LivingEntity target, Vec3 at) {
        ActiveMechanic m = SpinMaster.mech(owner, SCAN);
        if (m == null) return;
        switch (zone(target, at)) {
            case LEG -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    (int) Math.round(m.number("leg_seconds", 2) * 20), Math.max(0, (int) m.number("leg_level", 3) - 1)), owner);
            case ARM -> {
                // Revisión de balance del 29-11-2026: una vez cada pocos segundos por objetivo (antes, casi permanente).
                long now = owner.level().getGameTime();
                Map<Integer, Long> hits = ARM_HITS.computeIfAbsent(owner.getUUID(), k -> new HashMap<>());
                hits.values().removeIf(t -> now - t > 20 * 60);
                Long last = hits.get(target.getId());
                if (last != null && now - last < Math.round(m.number("arm_icd_seconds", 6) * 20)) return;
                hits.put(target.getId(), now);
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, (int) Math.round(m.number("arm_seconds", 2) * 20),
                        Math.max(0, (int) m.number("arm_level", 1) - 1)), owner);
                if (target instanceof Player pl && !pl.getMainHandItem().isEmpty()) {
                    pl.getCooldowns().addCooldown(pl.getMainHandItem().getItem(), (int) Math.round(m.number("disarm_seconds", 0.5) * 20));
                }
            }
            default -> target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, (int) Math.round(m.number("head_blind_seconds", 1) * 20), 0), owner);
        }
    }

    private static void scanTick(ServerPlayer p, ActiveMechanic m, long now) {
        SpinState.State st = SpinState.of(p);
        if (st.chargeStart < 0) return;
        // La visión no depende de tener Giro (antes, con la barra a 0 no se veía nada): el coste solo se cobra si hay.
        if (st.spin > 0) SpinState.add(p, st, -m.number("spin_cost_per_second", 0.05) / 20);
        if (now % 4 != 0) return;
        double range = m.number("scan_range", 24);
        List<Integer> ids = new ArrayList<>();
        List<LivingEntity> seen = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
                e -> Hostility.hostile(p, e) && e.distanceToSqr(p) <= range * range);
        for (LivingEntity e : seen) ids.add(e.getId());
        List<ServerPlayer> viewers = new ArrayList<>();
        viewers.add(p);
        if (AbilityService.has(p, SpinMaster.SHARED_WEAK_POINT)) {
            double share = SpinMaster.number(SpinMaster.SHARED_WEAK_POINT, "visible_range", 32);
            for (ServerPlayer o : p.serverLevel().players()) {
                if (o != p && o.distanceToSqr(p) <= share * share && Allies.isAlly(p, o)) viewers.add(o);
            }
        }
        for (ServerPlayer v : viewers) {
            Net.toPlayer(v, new Scan(ids, 10));
            for (LivingEntity e : seen) {
                double h = e.getBbHeight();
                v.serverLevel().sendParticles(v, WEAK, true, e.getX(), e.getY() + h * 0.9, e.getZ(), 1, 0.05, 0.05, 0.05, 0);
                v.serverLevel().sendParticles(v, WEAK, true, e.getX(), e.getY() + h * 0.6, e.getZ(), 1, 0.2, 0.05, 0.2, 0);
                v.serverLevel().sendParticles(v, WEAK, true, e.getX(), e.getY() + h * 0.2, e.getZ(), 1, 0.1, 0.05, 0.1, 0);
            }
        }
    }

    // ------------------------------------------------------------------ Hilos de Giro (Trampero)

    private static void threadTick(ServerPlayer p, ActiveMechanic m, long now) {
        List<SphereEntity> mines = new ArrayList<>();
        for (SphereEntity e : SpinThrow.spheresOf(p)) if (e.state() == SphereEntity.MINE) mines.add(e);
        if (mines.isEmpty()) return;
        // Giro por mina armada.
        if (now % 40 == 0) {
            double per = m.number("mine_spin", 0.01), cap = m.number("mine_spin_cap", 0.20);
            SpinState.State st = SpinState.of(p);
            for (SphereEntity mine : mines) {
                if (mine.mineSpinGiven + 1.0E-9 >= cap) continue;
                mine.mineSpinGiven += per;
                if (!GoldenRectangle.active(p)) SpinState.add(p, st, per);
            }
        }
        double range = m.number("thread_range", 8);
        ServerLevel level = p.serverLevel();
        Map<Integer, Long> hits = THREAD_HITS.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        SpinState.State st = SpinState.of(p);
        boolean spinII = st.spin >= SpinMaster.g("threshold_2", 0.66);
        for (int i = 0; i < mines.size(); i++) {
            for (int j = i + 1; j < mines.size(); j++) {
                SphereEntity a = mines.get(i), b = mines.get(j);
                if (a.distanceTo(b) > range) continue;
                Vec3 pa = a.position(), pb = b.position();
                if (now % 5 == 0) {
                    Vec3 d = pb.subtract(pa);
                    int n = (int) Math.max(2, d.length() * 1.5);
                    for (int k = 0; k <= n; k++) {
                        Vec3 at = pa.add(d.scale(k / (double) n));
                        level.sendParticles(THREAD, at.x, at.y, at.z, 1, 0, 0, 0, 0);
                    }
                }
                if (now % 2 != 0) continue;
                AABB box = new AABB(pa, pb).inflate(0.6);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> Hostility.hostile(p, x))) {
                    if (e.getBoundingBox().inflate(0.2).clip(pa, pb).isEmpty() && !e.getBoundingBox().contains(pa)) continue;
                    Long last = hits.get(e.getId());
                    if (last != null && now - last < 20) continue;
                    hits.put(e.getId(), now);
                    double dmg = SphereHits.impactDamage(a, p, e, st, spinII) * m.number("thread_damage", 0.40);
                    e.invulnerableTime = 0;
                    e.hurt(SpinMaster.sphereSource(level, a, p), (float) dmg);
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, (int) Math.round(m.number("thread_slow_seconds", 1) * 20),
                            Math.max(0, (int) m.number("thread_slow_level", 2) - 1)), p);
                    level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.5), e.getZ(), 6, 0.2, 0.2, 0.2, 0.2);
                }
            }
        }
        hits.values().removeIf(t -> now - t > 100);
    }

    /** Factor de daño de la mina {@code index} (0 = la primera) en una detonación en cadena del Giro Reverso. */
    static double chainFactor(ServerPlayer p, int index) {
        return 1 + index * SpinMaster.mech(p, SpinMaster.SPIN_MINE, "chain_bonus", 0);
    }

    // ------------------------------------------------------------------ tic

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        if (!SpinMaster.isSpinMaster(p)) {
            Rider r = RIDERS.remove(p.getUUID());
            if (r != null && r.mountId != -1 && p.level().getEntity(r.mountId) instanceof LivingEntity old) mountBuff(old, 0);
            return;
        }
        long now = p.level().getGameTime();
        ActiveMechanic horse = SpinMaster.mech(p, HORSE_ENERGY);
        if (horse != null) riderTick(p, horse);
        ActiveMechanic scan = SpinMaster.mech(p, SCAN);
        if (scan != null) scanTick(p, scan, now);
        ActiveMechanic mines = SpinMaster.mech(p, SpinMaster.SPIN_MINE);
        if (mines != null && mines.number("thread_range", 0) > 0) threadTick(p, mines, now);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Rider r = RIDERS.remove(event.getEntity().getUUID());
        if (r != null && r.mountId != -1 && event.getEntity().level().getEntity(r.mountId) instanceof LivingEntity old) mountBuff(old, 0);
        THREAD_HITS.remove(event.getEntity().getUUID());
        ARM_HITS.remove(event.getEntity().getUUID());
    }

    // ------------------------------------------------------------------ red

    public static int register(SimpleChannel channel, int id) {
        channel.messageBuilder(Scan.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Scan::encode).decoder(Scan::decode).consumerMainThread(Scan::handle).add();
        return id;
    }

    /** Servidor → cliente: enemigos escaneados (brillan a través de las paredes) durante {@code ticks}. */
    public record Scan(List<Integer> ids, int ticks) {
        private static final int MAX = 64;

        public void encode(FriendlyByteBuf buf) {
            int n = Math.min(MAX, ids.size());
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) buf.writeVarInt(ids.get(i));
            buf.writeVarInt(ticks);
        }

        public static Scan decode(FriendlyByteBuf buf) {
            int n = Math.min(MAX, buf.readVarInt());
            List<Integer> ids = new ArrayList<>();
            for (int i = 0; i < n; i++) ids.add(buf.readVarInt());
            return new Scan(ids, buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.spin.ScanClient.onScan(this));
        }
    }
}
