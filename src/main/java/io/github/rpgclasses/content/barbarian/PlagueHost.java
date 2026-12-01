package io.github.rpgclasses.content.barbarian;

import com.google.gson.JsonObject;
import io.github.rpgclasses.content.BarbarianSubclasses;
import io.github.rpgclasses.content.Hostility;
import io.github.rpgclasses.content.race.Races;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.registry.ReworkRegistry;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Huésped de la Plaga (Bárbaro, sustituye al Corruptor de Plagas; adenda de subclases del 29-11-2026, 5).
 *
 * <p>El Bárbaro lleva un parásito con barra de Saciedad (se guarda en sus contadores): cada muerte la sube y baja con el
 * tiempo. Saciado, sus golpes llegan más lejos (latigazo de tentáculo), roban vida y contagian la Plaga; hambriento, el
 * parásito le muerde pero pega más fuerte. Con la tecla de la subclase el parásito salta a lo que mira y, según el
 * cuerpo, hace una cosa: <b>simbiosis</b> con un aliado (sus golpes roban vida, pasa más hambre), <b>roer</b> a un
 * enemigo (le quita vida y hambre y su dueño lo ve a través de las paredes; leche o un golpe del Bárbaro lo sacan) o
 * <b>nido</b> en un animal (si muere salen larvas que atacan a los enemigos). Mientras está fuera se pierden sus
 * ventajas y la Saciedad se congela; vuelve solo al morir el huésped o al acabar, con lo que ha comido.
 */
public final class PlagueHost {
    public static final String MECH = "plague_host";
    public static final String RELEASE = Ids.NS + ":release_parasite";
    private static final String COUNTER = "parasite_satiety";
    private static final UUID REACH_ID = UUID.fromString("5f2a7c3e-8d1b-4e69-a0c4-3b9e7d1f6a25");
    public static final int SYMBIOSIS = 0, GNAW = 1, NEST = 2;

    private static final class Host {
        int entityId;
        int type;
        long start;
        long until;
        double gained;
    }

    private static final Map<UUID, Host> OUT = SessionState.track(new HashMap<>());
    private static final Map<UUID, String> SENT = SessionState.track(new HashMap<>());

    /** Instancia solo para el bus de eventos. */
    public PlagueHost() {
    }

    public static void register() {
        AbilityService.register(RELEASE, PlagueHost::release);
    }

    // ------------------------------------------------------------------ saciedad

    public static double satiety(ServerPlayer p) {
        PlayerClassData data = PlayerClassDataProvider.get(p);
        return data == null ? 0.5 : data.counters.getOrDefault(COUNTER, 500) / 1000.0;
    }

    private static void setSatiety(ServerPlayer p, double v) {
        PlayerClassData data = PlayerClassDataProvider.get(p);
        if (data != null) data.counters.put(COUNTER, (int) Math.round(Math.max(0, Math.min(1, v)) * 1000));
    }

    /** Saciado y con el parásito dentro: latigazos, robo de vida y Plaga. */
    public static boolean sated(ServerPlayer p) {
        ActiveMechanic m = MechanicService.find(p, MECH);
        return m != null && !OUT.containsKey(p.getUUID()) && satiety(p) > m.number("sated_threshold", 0.6);
    }

    private static boolean hungry(ServerPlayer p, ActiveMechanic m) {
        return !OUT.containsKey(p.getUUID()) && satiety(p) < m.number("hungry_threshold", 0.2);
    }

    // ------------------------------------------------------------------ soltar

    private static boolean release(ServerPlayer p, JsonObject params) {
        if (MechanicService.find(p, MECH) == null) return false;
        if (OUT.containsKey(p.getUUID())) {
            p.displayClientMessage(Component.translatable("message.rites_and_paths.parasite_out"), true);
            return false;
        }
        LivingEntity target = looked(p, AbilityService.number(params, "range", 8));
        if (target == null) {
            p.displayClientMessage(Component.translatable("message.rites_and_paths.parasite_no_target"), true);
            return false;
        }
        int type;
        if (Allies.isAlly(p, target)) type = SYMBIOSIS;
        else if (target instanceof Animal && !Hostility.hostile(p, target)) type = NEST;
        else if (Allies.isEnemy(p, target)) type = GNAW;
        else return false;
        Host h = new Host();
        h.entityId = target.getId();
        h.type = type;
        String[] keys = {"symbiosis_seconds", "gnaw_seconds", "nest_seconds"};
        double[] defaults = {20, 15, 30};
        int ticks = AbilityService.ticks(params, keys[type], defaults[type]);
        h.start = p.level().getGameTime();
        h.until = h.start + ticks;
        OUT.put(p.getUUID(), h);
        reach(p, 0);
        if (type == SYMBIOSIS && target instanceof Player) target.addEffect(new MobEffectInstance(MobEffects.HUNGER, ticks, 0), p);
        if (type == GNAW && target instanceof Player) target.addEffect(new MobEffectInstance(MobEffects.HUNGER, ticks, 1), p);
        trail(p.serverLevel(), p.getEyePosition(), target.position().add(0, target.getBbHeight() / 2, 0));
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 1f, 0.6f);
        p.displayClientMessage(Component.translatable("message.rites_and_paths.parasite_" + new String[] {"symbiosis", "gnaw", "nest"}[type]), true);
        sync(p);
        return true;
    }

    private static LivingEntity looked(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(range));
        HitResult block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, new AABB(eye, end).inflate(1),
                e -> e instanceof LivingEntity l && l.isAlive() && e != p && !e.isSpectator());
        return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
    }

    /** El parásito vuelve a su dueño con lo que ha comido. */
    private static void end(ServerPlayer p, Host h, Entity host) {
        OUT.remove(p.getUUID());
        setSatiety(p, satiety(p) + h.gained);
        if (host != null) trail(p.serverLevel(), host.position().add(0, host.getBbHeight() / 2, 0), p.getEyePosition());
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1f, 0.7f);
        p.displayClientMessage(Component.translatable("message.rites_and_paths.parasite_back"), true);
        sync(p);
    }

    private static void trail(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.min(30, d.length() * 2);
        for (int i = 0; i <= n; i++) {
            Vec3 at = a.add(d.scale(i / (double) Math.max(1, n)));
            level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
        }
    }

    // ------------------------------------------------------------------ tic

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) {
            if (OUT.remove(p.getUUID()) != null || SENT.containsKey(p.getUUID())) {
                reach(p, 0);
                SENT.remove(p.getUUID());
                Net.toPlayer(p, new Sync(false, 0, false, 0, -1));
            }
            return;
        }
        long now = p.level().getGameTime();
        Host h = OUT.get(p.getUUID());
        if (h != null) {
            hostTick(p, h, now);
        } else if (p.isAlive()) {
            // Hambriento, el parásito muerde, pero nunca mata: si no, un Bárbaro quieto (AFK) moriría una y otra vez,
            // porque la Saciedad se guarda al morir y solo sube matando.
            float bite = (float) m.number("hungry_damage", 0.5);
            if (now % 20 == 0 && hungry(p, m) && p.getHealth() - bite >= 1) {
                p.hurt(plagueSource(p, null), bite);
            }
            long decayTicks = Math.max(1, Math.round(m.number("decay_interval_seconds", 30) * 20));
            if (now % decayTicks == 0) {
                setSatiety(p, satiety(p) - m.number("decay_per_second", 0.01));
            }
            reach(p, sated(p) ? m.number("sated_reach", 2) : 0);
        }
        if (now % 10 == 0) sync(p);
    }

    private static void hostTick(ServerPlayer p, Host h, long now) {
        Entity e = p.level().getEntity(h.entityId);
        if (!(e instanceof LivingEntity host) || !host.isAlive() || now >= h.until || host.distanceToSqr(p) > 96 * 96) {
            end(p, h, e);
            return;
        }
        JsonObject params = AbilityService.params(RELEASE);
        ServerLevel level = p.serverLevel();
        if (now % 10 == 0) {
            level.sendParticles(ParticleTypes.SQUID_INK, host.getX(), host.getY(0.7), host.getZ(), 3, 0.2, 0.3, 0.2, 0.01);
        }
        if ((h.type == GNAW || h.type == NEST) && now % 20 == 0) {
            double baseDamage = h.type == GNAW ? AbilityService.number(params, "gnaw_damage", 1) : AbilityService.number(params, "nest_damage", 0.5);
            double satietyRate = h.type == GNAW ? AbilityService.number(params, "gnaw_satiety", 0.02) : AbilityService.number(params, "nest_bite_satiety", 0.01);
            float damage = (float) (baseDamage * (Races.isBoss(host) ? AbilityService.number(params, "boss_factor", 0.5) : 1));
            host.invulnerableTime = 0;
            if (host.hurt(plagueSource(host, p), damage)) h.gained += damage * satietyRate;
        }
    }

    private static DamageSource plagueSource(LivingEntity victim, ServerPlayer owner) {
        return new DamageSource(victim.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(BarbarianSubclasses.PLAGUE_DAMAGE), owner);
    }

    /** Latigazo de tentáculo: +2 bloques de alcance cuerpo a cuerpo mientras está saciado. */
    private static void reach(ServerPlayer p, double amount) {
        AttributeInstance reach = p.getAttribute(ForgeMod.ENTITY_REACH.get());
        if (reach == null) return;
        AttributeModifier old = reach.getModifier(REACH_ID);
        if (old != null && Math.abs(old.getAmount() - amount) < 1.0E-6) return;
        if (old != null) reach.removeModifier(REACH_ID);
        if (amount > 0) reach.addTransientModifier(new AttributeModifier(REACH_ID, "rites_and_paths:parasite_reach", amount,
                AttributeModifier.Operation.ADDITION));
    }

    // ------------------------------------------------------------------ combate

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        Entity src = event.getSource().getEntity();
        // Golpes del Bárbaro.
        ActiveMechanic m = src instanceof ServerPlayer sp && event.getSource().getDirectEntity() == sp ? MechanicService.find(sp, MECH) : null;
        if (m != null && src instanceof ServerPlayer p) {
            Host h = OUT.get(p.getUUID());
            if (h != null && h.type == GNAW && h.entityId == target.getId() && target instanceof Player) {
                end(p, h, target); // a un jugador roído, un golpe del Bárbaro le arranca el parásito y vuelve
                return;
            }
            if (sated(p)) {
                p.heal((float) (event.getAmount() * m.number("sated_lifesteal", 0.10)));
                trail(p.serverLevel(), p.getEyePosition(), target.position().add(0, target.getBbHeight() / 2, 0));
            } else if (hungry(p, m)) {
                event.setAmount((float) (event.getAmount() * (1 + m.number("hungry_bonus", 0.15))));
            }
            return;
        }
        // Simbiosis: los golpes del aliado parasitado roban vida (también si el aliado es otro jugador, que no tiene la
        // mecánica: por eso esto no puede ir detrás de un return del bloque del Bárbaro).
        if (src instanceof LivingEntity ally && event.getSource().getDirectEntity() == ally) {
            for (Map.Entry<UUID, Host> e : OUT.entrySet()) {
                Host h = e.getValue();
                if (h.type != SYMBIOSIS || h.entityId != ally.getId()) continue;
                float heal = (float) (event.getAmount() * AbilityService.number(AbilityService.params(RELEASE), "symbiosis_lifesteal", 0.10));
                ally.heal(heal);
                h.gained += heal * AbilityService.number(AbilityService.params(RELEASE), "symbiosis_satiety", 0.02);
            }
        }
    }

    @SubscribeEvent
    public void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || dead.getServer() == null) return;
        // Muerte a manos del Bárbaro: el parásito come.
        if (event.getSource().getEntity() instanceof ServerPlayer p && !OUT.containsKey(p.getUUID())) {
            ActiveMechanic m = MechanicService.find(p, MECH);
            if (m != null && dead != p) {
                double divisor = m.number("kill_satiety_health_divisor", 5);
                double gain = divisor > 0 ? dead.getMaxHealth() / divisor / 100.0 : 0;
                setSatiety(p, satiety(p) + gain);
            }
        }
        // El huésped muere: el parásito vuelve; si era un nido, salen las larvas.
        for (Map.Entry<UUID, Host> e : new HashMap<>(OUT).entrySet()) {
            Host h = e.getValue();
            if (h.entityId != dead.getId()) continue;
            ServerPlayer owner = dead.getServer().getPlayerList().getPlayer(e.getKey());
            if (owner == null) {
                OUT.remove(e.getKey());
                continue;
            }
            if (h.type == NEST) {
                JsonObject params = AbilityService.params(RELEASE);
                double nestSeconds = AbilityService.number(params, "nest_seconds", 30);
                double elapsedSeconds = (dead.level().getGameTime() - h.start) / 20.0;
                double progress = nestSeconds <= 0 ? 1 : Math.min(1.0, Math.max(0.0, elapsedSeconds / nestSeconds));
                int minLarvae = (int) AbilityService.number(params, "larvae_min", 1);
                int maxLarvae = (int) AbilityService.number(params, "larvae", 3);
                int n = minLarvae + (int) Math.round((maxLarvae - minLarvae) * progress);
                int life = AbilityService.ticks(params, "larva_seconds", 20);
                for (int i = 0; i < n; i++) {
                    Larva larva = ReworkRegistry.LARVA.get().create(dead.level());
                    if (larva == null) break;
                    larva.moveTo(dead.getX(), dead.getY() + 0.2, dead.getZ(), dead.getRandom().nextFloat() * 360, 0);
                    larva.setup(owner, life);
                    dead.level().addFreshEntity(larva);
                }
                h.gained += AbilityService.number(params, "nest_satiety", 0.2);
                ((ServerLevel) dead.level()).sendParticles(ParticleTypes.SQUID_INK, dead.getX(), dead.getY(0.5), dead.getZ(), 20, 0.4, 0.4, 0.4, 0.05);
            }
            end(owner, h, dead);
        }
    }

    /** Leche: un jugador roído se quita el parásito. */
    @SubscribeEvent
    public void onDrink(LivingEntityUseItemEvent.Finish event) {
        if (!event.getItem().is(Items.MILK_BUCKET) || event.getEntity().getServer() == null) return;
        for (Map.Entry<UUID, Host> e : new HashMap<>(OUT).entrySet()) {
            if (e.getValue().type != GNAW || e.getValue().entityId != event.getEntity().getId()) continue;
            ServerPlayer owner = event.getEntity().getServer().getPlayerList().getPlayer(e.getKey());
            if (owner != null) end(owner, e.getValue(), event.getEntity());
            else OUT.remove(e.getKey());
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Host h = OUT.remove(p.getUUID());
        if (h != null) setSatiety(p, satiety(p) + h.gained);
        SENT.remove(p.getUUID());
        reach(p, 0);
    }

    // ------------------------------------------------------------------ red

    private static void sync(ServerPlayer p) {
        Host h = OUT.get(p.getUUID());
        long now = p.level().getGameTime();
        int seconds = h == null ? 0 : (int) Math.max(0, (h.until - now + 19) / 20);
        Sync msg = new Sync(true, (float) satiety(p), h != null, seconds, h == null ? -1 : h.entityId);
        String key = msg.toString();
        if (key.equals(SENT.get(p.getUUID()))) return;
        SENT.put(p.getUUID(), key);
        Net.toPlayer(p, msg);
    }

    public static int register(SimpleChannel channel, int id) {
        channel.messageBuilder(Sync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Sync::encode).decoder(Sync::decode).consumerMainThread(Sync::handle).add();
        return id;
    }

    /** Servidor → cliente: Saciedad (0..1, en pasos del 1 %), si el parásito está fuera, segundos que le quedan y huésped. */
    public record Sync(boolean host, float satiety, boolean out, int seconds, int hostId) {
        @Override
        public String toString() {
            return host + ":" + Math.round(satiety * 100) + ":" + out + ":" + seconds + ":" + hostId;
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBoolean(host);
            buf.writeFloat(satiety);
            buf.writeBoolean(out);
            buf.writeVarInt(seconds);
            buf.writeVarInt(hostId + 1);
        }

        public static Sync decode(FriendlyByteBuf buf) {
            return new Sync(buf.readBoolean(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt() - 1);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.barbarian.PlagueHostClient.onSync(this));
        }
    }
}
