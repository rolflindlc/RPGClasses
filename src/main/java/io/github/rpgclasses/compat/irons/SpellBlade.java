package io.github.rpgclasses.compat.irons;

import com.google.gson.JsonElement;
import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.content.RogueAbilities;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import io.github.rpgclasses.server.WeaponClassifier;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.MagicHelper;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ICastData;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Hechizo en la hoja (Hoja Arcana, adenda de subclases del 29-11-2026, 2.2).
 *
 * <p>Con un arma ligera en la mano, lanzar un conjuro ofensivo (libro o espada de Iron's) no lo lanza: se guarda en la hoja,
 * gastando ya su maná y su recarga. El siguiente golpe cuerpo a cuerpo lo descarga sobre el objetivo, con más poder
 * (más aún desde invisibilidad): el Pícaro mira al objetivo un instante (los proyectiles y rayos salen hacia él) y se
 * marca al objetivo para los conjuros dirigidos. Mientras está guardado se pierde maná, y si te golpean estalla contra
 * ti.
 */
public final class SpellBlade {
    public static final String MECH = "spell_blade";
    private static final String TARGET_DATA = "io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData";

    private record Stored(String spellId, int level) {}

    private record Pending(Stored spell, int targetId, double factor) {}

    private record Release(String spellId, double factor, long expires) {}

    private static final Map<UUID, Deque<Stored>> STORED = SessionState.track(new HashMap<>());
    private static final Map<UUID, Pending> PENDING = SessionState.track(new HashMap<>());
    private static final Map<UUID, Release> RELEASES = SessionState.track(new HashMap<>());
    private static boolean releasing;

    /** Durante la descarga (para no cobrar el Sigilo dos veces). */
    static boolean releasing() {
        return releasing;
    }

    /** Multiplicador del daño de un conjuro descargado desde la hoja (1 si no lo es). */
    static double damageFactor(ServerPlayer player, String spellId) {
        Release r = RELEASES.get(player.getUUID());
        if (r == null || player.server.getTickCount() > r.expires()) return 1;
        return spellId == null || spellId.equals(r.spellId()) ? r.factor() : 1;
    }

    // ------------------------------------------------------------------ guardar

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPreCast(SpellPreCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer || event.isCanceled()) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        CastSource source = event.getCastSource();
        if (m == null || (source != CastSource.SPELLBOOK && source != CastSource.SWORD) || IronsCompat.hasLoan(p)) return;
        if (!Ids.LIGHT.equals(WeaponClassifier.classify(p.getMainHandItem()).discipline())) return;
        AbstractSpell spell = SpellRegistry.getSpell(new ResourceLocation(event.getSpellId()));
        if (spell == null || "irons_spellbooks:none".equals(spell.getSpellId()) || !storable(spell, event.getSpellLevel(), p, m)) return;
        Deque<Stored> stored = STORED.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
        if (stored.size() >= (int) Math.round(m.number("max_stored", 1))) return; // llena: se lanza normal
        event.setCanceled(true);
        MagicData magic = MagicData.getPlayerMagicData(p);
        if (!p.isCreative() && source.consumesMana()) {
            magic.setMana(Math.max(0, magic.getMana() - spell.getManaCost(event.getSpellLevel())));
            IronsCompat.syncMana(p, magic);
        }
        if (source.respectsCooldown() && MagicHelper.MAGIC_MANAGER != null) MagicHelper.MAGIC_MANAGER.addCooldown(p, spell, source);
        stored.addLast(new Stored(event.getSpellId(), event.getSpellLevel()));
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8f, 1.6f);
        p.displayClientMessage(Component.translatable("message.rites_and_paths.spell_blade_stored", spell.getDisplayName(p)), true);
    }

    /**
     * ¿Se puede guardar en la hoja? Solo los ofensivos (revisión del 01-12-2026): los que enseñan daño en su
     * descripción, más los de {@code offensive_spells} (ralentizar, enraizar…), y nunca los de {@code support_spells}
     * ni los continuos (rayo de escarcha, aliento…), que al soltarse desde la hoja solo durarían un tic. Los demás se
     * lanzan normal aunque lleves un arma ligera.
     */
    private static boolean storable(AbstractSpell spell, int level, ServerPlayer p, ActiveMechanic m) {
        String id = spell.getSpellId();
        if (spell.getCastType() == CastType.CONTINUOUS || listed(m, "support_spells", id)) return false;
        return listed(m, "offensive_spells", id) || showsDamage(spell, level, p);
    }

    private static boolean listed(ActiveMechanic m, String key, String spellId) {
        JsonElement list = m.params().get(key);
        if (list == null || !list.isJsonArray()) return false;
        for (JsonElement e : list.getAsJsonArray()) {
            if (e.isJsonPrimitive() && spellId.equals(e.getAsString())) return true;
        }
        return false;
    }

    /** Su descripción de Iron's tiene una línea de daño ("Daño", "Daño en área"…; no "reducción de daño"). */
    private static boolean showsDamage(AbstractSpell spell, int level, ServerPlayer p) {
        try {
            for (MutableComponent line : spell.getUniqueInfo(level, p)) {
                if (line.getContents() instanceof TranslatableContents t && t.getKey().contains("damage")
                        && !t.getKey().contains("damage_reduction") && !t.getKey().contains("reduced_damage")) return true;
            }
        } catch (RuntimeException e) {
            RpgClasses.LOGGER.debug("[rites_and_paths] Hechizo en la hoja: sin descripción de {}", spell.getSpellId(), e);
        }
        return false;
    }

    // ------------------------------------------------------------------ descargar y estallar

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        // Te golpean con un conjuro guardado: estalla contra ti (la mitad de su poder, como daño mágico extra).
        if (target instanceof ServerPlayer p && event.getSource().getEntity() != null && event.getSource().getEntity() != p) {
            Deque<Stored> stored = STORED.get(p.getUUID());
            ActiveMechanic m = MechanicService.find(p, MECH);
            if (stored != null && !stored.isEmpty() && m != null) {
                Stored s = stored.pollFirst();
                AbstractSpell spell = SpellRegistry.getSpell(new ResourceLocation(s.spellId()));
                float backlash = spell == null ? 2 : spell.getSpellPower(s.level(), p) * (float) m.number("backlash_fraction", 0.5);
                event.setAmount(event.getAmount() + Math.max(1, backlash));
                ((ServerLevel) p.level()).sendParticles(ParticleTypes.WITCH, p.getX(), p.getY(1), p.getZ(), 20, 0.4, 0.5, 0.4, 0.1);
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.6f);
            }
        }
        // Golpe cuerpo a cuerpo: descarga el primer conjuro guardado al final del tic (tras el golpe).
        if (event.getSource().getEntity() instanceof ServerPlayer p && event.getSource().getDirectEntity() == p && target != p) {
            Deque<Stored> stored = STORED.get(p.getUUID());
            ActiveMechanic m = MechanicService.find(p, MECH);
            if (stored == null || stored.isEmpty() || m == null || PENDING.containsKey(p.getUUID())) return;
            double factor = 1 + (RogueAbilities.isStealthed(p) ? m.number("stealth_bonus", 0.5) : m.number("power_bonus", 0.25));
            PENDING.put(p.getUUID(), new Pending(stored.pollFirst(), target.getId(), factor));
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        Pending pending = PENDING.remove(p.getUUID());
        if (pending != null) release(p, pending);
        Deque<Stored> stored = STORED.get(p.getUUID());
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (stored == null || stored.isEmpty()) return;
        if (m == null) {
            stored.clear();
            return;
        }
        if (p.tickCount % 20 == 0 && !p.isCreative()) {
            MagicData magic = MagicData.getPlayerMagicData(p);
            float max = (float) p.getAttributeValue(io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA.get());
            magic.setMana(Math.max(0, magic.getMana() - max * (float) m.number("mana_drain", 0.02) * stored.size()));
            IronsCompat.syncMana(p, magic);
        }
        if (p.tickCount % 5 == 0) {
            ((ServerLevel) p.level()).sendParticles(ParticleTypes.ENCHANT, p.getX(), p.getY(0.6), p.getZ(), 3 * stored.size(), 0.3, 0.3, 0.3, 0.2);
        }
    }

    private static void release(ServerPlayer p, Pending pending) {
        if (!(p.level().getEntity(pending.targetId()) instanceof LivingEntity target) || !target.isAlive()) return;
        AbstractSpell spell = SpellRegistry.getSpell(new ResourceLocation(pending.spell().spellId()));
        if (spell == null) return;
        MagicData magic = MagicData.getPlayerMagicData(p);
        float yaw = p.getYRot(), pitch = p.getXRot(), head = p.getYHeadRot();
        Vec3 to = target.getBoundingBox().getCenter().subtract(p.getEyePosition());
        float lookYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90f;
        float lookPitch = (float) -(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
        RELEASES.put(p.getUUID(), new Release(pending.spell().spellId(), pending.factor(), p.server.getTickCount() + 40));
        releasing = true;
        try {
            p.setYRot(lookYaw);
            p.setXRot(lookPitch);
            p.setYHeadRot(lookYaw);
            setTarget(magic, target);
            target.invulnerableTime = 0;
            spell.castSpell(p.level(), pending.spell().level(), p, CastSource.COMMAND, false);
        } catch (RuntimeException e) {
            RpgClasses.LOGGER.debug("[rites_and_paths] Hechizo en la hoja: no se pudo descargar {}", pending.spell().spellId(), e);
        } finally {
            releasing = false;
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.setYHeadRot(head);
        }
        ((ServerLevel) p.level()).sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY(0.6), target.getZ(), 15, 0.3, 0.4, 0.3, 0.2);
    }

    /** Marca al objetivo para los conjuros dirigidos (clase fuera de la API de Iron's: por reflexión). */
    private static void setTarget(MagicData magic, LivingEntity target) {
        try {
            Object data = Class.forName(TARGET_DATA, true, SpellBlade.class.getClassLoader()).getConstructor(LivingEntity.class).newInstance(target);
            magic.setAdditionalCastData((ICastData) data);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            RpgClasses.LOGGER.debug("[rites_and_paths] Hechizo en la hoja: sin datos de objetivo de Iron's", e);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STORED.remove(id);
        PENDING.remove(id);
        RELEASES.remove(id);
    }
}
