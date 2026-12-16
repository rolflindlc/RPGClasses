package io.github.rpgclasses.content.paladin;

import io.github.rpgclasses.content.PaladinPerks;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cruzado (Paladín, sustituye a Tierra Consagrada con el id {@code unyielding_bastion}; rework del 16-12-2026).
 * <ul>
 *   <li><b>Fe Armada:</b> poder de la escuela sagrada de Iron's por cada punto de armadura (modificador revisado cada
 *       segundo).</li>
 *   <li><b>Aura de Cruzada:</b> aura que sigue al Paladín y hace daño sagrado por segundo a los enemigos de dentro,
 *       escalado con su poder sagrado (×2 a no-muertos y mobs del Nether). No gasta el tiempo de invulnerabilidad del
 *       objetivo, así que no le quita golpes al Paladín ni a sus aliados.</li>
 *   <li><b>Comunión:</b> mientras lanza un conjuro sagrado (de {@code SpellOnCastEvent} al final de {@code castSpell}),
 *       los efectos beneficiosos que se aplica a sí mismo y lo que se cura llegan también, reducidos, a los aliados
 *       dentro del aura.</li>
 *   <li><b>Baluarte Radiante</b> (hito 5): durante el Baluarte el aura crece y pega más, y los conjuros sagrados no
 *       cuestan maná ({@link #holyManaFactor}).</li>
 *   <li>Contrapartida: menos daño cuerpo a cuerpo con armas ({@link #meleeFactor}).</li>
 * </ul>
 * Sin Iron's Spellbooks, la Fe Armada, la Comunión y el maná no hacen nada; el aura sigue funcionando.
 */
public final class Crusader {
    public static final String MECH = "crusader";
    public static final String RADIANT = Ids.NS + ":radiant_bulwark";
    public static final String HOLY_SCHOOL = "irons_spellbooks:holy";
    private static final UUID ARMED_FAITH = UUID.fromString("5b8e2f41-7c3d-4a96-8e1b-2d4f6a9c0e37");
    private static final DustParticleOptions LIGHT = new DustParticleOptions(new Vector3f(1f, 0.9f, 0.45f), 1.0f);

    /** Cruzado que está lanzando un conjuro sagrado ahora mismo (hilo del servidor). */
    private static ServerPlayer casting;
    private static boolean sharing;
    /** Efectos que compartir al final del tick (no se añaden efectos dentro del evento de añadir efecto). */
    private static final List<Runnable> PENDING = new ArrayList<>();
    private static final Map<UUID, Long> LAST_PULSE = SessionState.track(new HashMap<>());

    public Crusader() {}

    private static Attribute ironsAttribute(String path) {
        return ForgeRegistries.ATTRIBUTES.getValue(new ResourceLocation("irons_spellbooks", path));
    }

    private static boolean radiant(ServerPlayer p) {
        return p.hasEffect(ModEffects.BULWARK.get()) && AbilityService.has(p, RADIANT);
    }

    /** Radio actual del aura (0 si no es Cruzado). */
    public static double auraRadius(ServerPlayer p) {
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) return 0;
        double r = m.number("crusade_radius", 3);
        if (radiant(p)) r *= AbilityService.number(AbilityService.params(RADIANT), "aura_multiplier", 2);
        return r;
    }

    // ------------------------------------------------------------------ tick: Fe Armada y aura

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (p.tickCount % 20 == 0) armedFaith(p, m);
        if (m == null || !p.isAlive() || p.isSpectator()) return;
        long now = p.level().getGameTime();
        if (now % 10 != 0) return;
        double radius = auraRadius(p);
        boolean shine = radiant(p);
        double perSecond = m.number("aura_damage_per_second", 0.5);
        if (shine) perSecond *= AbilityService.number(AbilityService.params(RADIANT), "aura_multiplier", 2);
        float base = (float) (perSecond / 2 * holyPower(p));
        ServerLevel level = p.serverLevel();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(PaladinPerks.HOLY_DAMAGE), p);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p.position(), p.position()).inflate(radius, 3, radius),
                e -> io.github.rpgclasses.content.Hostility.hostile(p, e) && e.distanceToSqr(p) <= radius * radius)) {
            float amount = base;
            if (e.getMobType() == MobType.UNDEAD || e.getType().is(PaladinPerks.NETHER_MOBS)) {
                amount *= (float) m.number("undead_nether_multiplier", 2);
            }
            if (amount <= 0) continue;
            int prev = e.invulnerableTime;
            e.invulnerableTime = 0;
            e.hurt(source, amount);
            e.invulnerableTime = prev;
            if (now % 20 == 0) level.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 2, 0.2, 0.3, 0.2, 0.01);
        }
        int n = (int) Math.max(10, radius * 6);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + (now / 10 % 2) * 0.5) / n;
            level.sendParticles(LIGHT, p.getX() + Math.cos(a) * radius, p.getY() + 0.15, p.getZ() + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    /** Poder sagrado efectivo (poder general × poder sagrado de Iron's; 1 sin Iron's). */
    private static double holyPower(ServerPlayer p) {
        double power = 1;
        for (String path : new String[] {"spell_power", "holy_spell_power"}) {
            Attribute a = ironsAttribute(path);
            AttributeInstance inst = a == null ? null : p.getAttribute(a);
            if (inst != null) power *= Math.max(0, inst.getValue());
        }
        return power;
    }

    /** Fe Armada: +poder sagrado por punto de armadura. */
    private static void armedFaith(ServerPlayer p, ActiveMechanic m) {
        Attribute holy = ironsAttribute("holy_spell_power");
        AttributeInstance inst = holy == null ? null : p.getAttribute(holy);
        if (inst == null) return;
        double amount = m == null ? 0 : p.getAttributeValue(Attributes.ARMOR) * m.number("holy_power_per_armor", 0.005);
        AttributeModifier cur = inst.getModifier(ARMED_FAITH);
        if (cur != null && Math.abs(cur.getAmount() - amount) < 1.0E-4) return;
        if (cur != null) inst.removeModifier(ARMED_FAITH);
        if (amount > 0) {
            inst.addTransientModifier(new AttributeModifier(ARMED_FAITH, "rites_and_paths:armed_faith", amount, AttributeModifier.Operation.ADDITION));
        }
    }

    // ------------------------------------------------------------------ Comunión (puente con Iron's)

    /** {@code SpellOnCastEvent}: empieza la ventana de un conjuro sagrado del Cruzado. */
    public static void castStart(ServerPlayer player, String schoolId) {
        casting = HOLY_SCHOOL.equals(schoolId) && MechanicService.find(player, MECH) != null ? player : null;
    }

    /** Fin de {@code castSpell} (mixin). */
    public static void castEnd() {
        casting = null;
    }

    /** Baluarte Radiante: los conjuros sagrados no cuestan maná mientras dura el Baluarte. */
    public static double holyManaFactor(ServerPlayer player, String schoolId) {
        if (!HOLY_SCHOOL.equals(schoolId) || MechanicService.find(player, MECH) == null || !radiant(player)) return 1;
        return Math.max(0, 1 - AbilityService.number(AbilityService.params(RADIANT), "holy_mana_discount", 1));
    }

    private static List<LivingEntity> communionTargets(ServerPlayer p) {
        double radius = auraRadius(p);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : Allies.alliesAround(p, radius, false)) out.add(e);
        return out;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEffectAdded(MobEffectEvent.Added event) {
        ServerPlayer p = casting;
        if (p == null || sharing || event.getEntity() != p) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (inst.getEffect().getCategory() != MobEffectCategory.BENEFICIAL) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) return;
        double share = m.number("communion_fraction", 0.5);
        int duration = (int) Math.round(inst.getDuration() * share);
        if (duration <= 0) return;
        MobEffectInstance copy = new MobEffectInstance(inst.getEffect(), duration, inst.getAmplifier(), inst.isAmbient(), inst.isVisible(), inst.showIcon());
        List<LivingEntity> targets = communionTargets(p);
        if (targets.isEmpty()) return;
        PENDING.add(() -> {
            sharing = true;
            try {
                for (LivingEntity t : targets) if (t.isAlive()) t.addEffect(new MobEffectInstance(copy), p);
            } finally {
                sharing = false;
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHeal(LivingHealEvent event) {
        ServerPlayer p = casting;
        if (p == null || sharing || event.getEntity() != p || event.getAmount() <= 0) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) return;
        float amount = (float) (event.getAmount() * m.number("communion_fraction", 0.5));
        List<LivingEntity> targets = communionTargets(p);
        if (targets.isEmpty() || amount <= 0) return;
        PENDING.add(() -> {
            sharing = true;
            try {
                for (LivingEntity t : targets) if (t.isAlive()) t.heal(amount);
            } finally {
                sharing = false;
            }
        });
        Long last = LAST_PULSE.get(p.getUUID());
        if (last == null || p.level().getGameTime() - last > 10) {
            LAST_PULSE.put(p.getUUID(), p.level().getGameTime());
            for (LivingEntity t : targets) io.github.rpgclasses.content.ClassFx.line(p, t, LIGHT, 8);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        List<Runnable> run = new ArrayList<>(PENDING);
        PENDING.clear();
        for (Runnable r : run) r.run();
    }

    // ------------------------------------------------------------------ contrapartida

    /** Contrapartida del Cruzado: multiplicador del daño cuerpo a cuerpo con armas. */
    public static double meleeFactor(ServerPlayer attacker) {
        ActiveMechanic m = MechanicService.find(attacker, MECH);
        return m == null ? 1 : Math.max(0, 1 - m.number("melee_penalty", 0.15));
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PULSE.remove(event.getEntity().getUUID());
        if (casting == event.getEntity()) casting = null;
        if (event.getEntity() instanceof ServerPlayer p) armedFaith(p, null);
    }
}
