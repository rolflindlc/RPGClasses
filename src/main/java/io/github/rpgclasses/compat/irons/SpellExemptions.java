package io.github.rpgclasses.compat.irons;

import io.github.rpgclasses.config.ServerConfig;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.server.DebugLog;
import io.github.rpgclasses.server.StatEngine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Conjuros que se lanzan sin el muro de Magia de la clase ({@code magic_wall_exempt_spells} en el JSON de la clase):
 * el Ranger lanza sin él los conjuros de flechas mágicas de Iron's (Flecha Mágica y Lluvia de Flechas).
 * Además, los conjuros de {@code fixedPowerSpells} (config del servidor; por defecto el Disparo de Dragón de
 * Lubbock's) no sufren el muro de ninguna clase y tampoco escalan con el poder de hechizo: siempre su poder estándar.
 *
 * <p>El muro es un modificador multiplicativo sobre el poder de hechizo ({@code poder × (1 − muro)}). Durante el
 * lanzamiento de uno de esos conjuros se añade el modificador contrario ({@code ×1/(1 − muro)}), de modo que el poder
 * queda sin muro, y se quita al terminar {@code castSpell} ({@link #end()}, llamado desde el mixin) o, como red de
 * seguridad, al final del tick. Iron's calcula el daño de esas flechas al lanzar, así que basta con esa ventana.
 * El muro del resto de conjuros, y el de las demás clases, no cambia.
 */
public final class SpellExemptions {
    private static final ResourceLocation SPELL_POWER = new ResourceLocation("irons_spellbooks", "spell_power");
    private static final UUID MODIFIER_ID = UUID.fromString("b3f2a6c0-4d1e-4b7a-9c58-2e6d0a7f1c93");
    private static final UUID FIXED_ID = UUID.fromString("5d8e1f42-7a39-4c06-b1d4-93e0c2a86f17");
    private static final UUID FIXED_SCHOOL_ID = UUID.fromString("e1a70b95-2c64-4f3d-8a58-b6d9143c07e2");
    /** Atributo de escuela neutralizado en un lanzamiento de poder fijo: jugador → atributo. */
    private static final java.util.Map<UUID, Attribute> FIXED_SCHOOL = io.github.rpgclasses.server.SessionState.track(new java.util.HashMap<>());
    private static final Set<UUID> ACTIVE = io.github.rpgclasses.server.SessionState.track(new HashSet<>());

    private SpellExemptions() {}

    /** ¿Es uno de los conjuros exentos de su clase? */
    static boolean exempt(ServerPlayer player, String spellId) {
        // Conjuros de poder fijo: sin muro para ninguna clase (ni para jugadores sin clase).
        if (isFixedPower(spellId)) return true;
        // Los conjuros raciales (Infernal, Moldeador) se lanzan sin el muro de Magia de la clase.
        if (RacialSpells.isRacialFor(player, spellId)) return true;
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null || data.state.classId == null) return false;
        ClassDef classDef = DefinitionStore.SERVER.classDef(data.state.classId);
        return classDef != null && classDef.magicWallExemptSpells().contains(spellId);
    }

    /** ¿Es un conjuro de poder fijo ({@code fixedPowerSpells} en la config del servidor)? */
    static boolean isFixedPower(String spellId) {
        return ServerConfig.FIXED_POWER_SPELLS.get().contains(spellId);
    }

    /**
     * Antes de ejecutar el conjuro (SpellOnCastEvent): si es de los exentos de su clase, quita el muro de Magia; si es
     * de poder fijo, deja el poder de hechizo (general y de escuela) en ×1 para cualquier jugador.
     */
    static void begin(ServerPlayer player, String spellId) {
        if (!exempt(player, spellId)) return;
        if (isFixedPower(spellId)) {
            fixPower(player, spellId);
            return;
        }
        // Adenda del Druida: la Flecha de Veneno es de la naturaleza, vetada (−100 %) para el Ranger. Durante el
        // lanzamiento se quita también ese muro de escuela.
        liftSchoolWall(player, spellId);
        double wall = StatEngine.wall(player, Ids.MAGIC);
        if (wall <= 0 || wall >= 1) return;
        Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(SPELL_POWER);
        AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(MODIFIER_ID, "rites_and_paths spell wall exemption",
                wall / (1 - wall), AttributeModifier.Operation.MULTIPLY_TOTAL));
        ACTIVE.add(player.getUUID());
        DebugLog.event(player, "conjuro", "{} se lanza sin el muro de Magia ({} %)", spellId, Math.round(wall * 100));
    }

    /**
     * Poder fijo: añade un modificador multiplicativo que deja el atributo en 1 (poder estándar del conjuro), con lo
     * que ni el muro de Magia ni el equipo, las ramas o los libros cambian su daño. Iron's calcula el poder como
     * {@code base del conjuro × spell_power × poder de su escuela}, así que se neutralizan los dos atributos.
     */
    private static void fixPower(ServerPlayer player, String spellId) {
        boolean changed = neutralize(player, ForgeRegistries.ATTRIBUTES.getValue(SPELL_POWER), FIXED_ID);
        io.redspace.ironsspellbooks.api.spells.AbstractSpell spell =
                io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell(new ResourceLocation(spellId));
        if (spell != null) {
            ResourceLocation school = spell.getSchoolType().getId();
            Attribute schoolPower = ForgeRegistries.ATTRIBUTES.getValue(
                    new ResourceLocation(school.getNamespace(), school.getPath() + "_spell_power"));
            if (neutralize(player, schoolPower, FIXED_SCHOOL_ID)) {
                FIXED_SCHOOL.put(player.getUUID(), schoolPower);
                changed = true;
            }
        }
        if (changed) {
            ACTIVE.add(player.getUUID());
            DebugLog.event(player, "conjuro", "{} se lanza con su poder estándar (sin muro ni escalado)", spellId);
        }
    }

    private static boolean neutralize(ServerPlayer player, Attribute attribute, UUID modifierId) {
        AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
        if (instance == null) return false;
        instance.removeModifier(modifierId);
        double value = instance.getValue();
        if (value <= 0 || Math.abs(value - 1) < 1e-6) return false;
        instance.addTransientModifier(new AttributeModifier(modifierId, "rites_and_paths fixed spell power",
                1 / value - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        return true;
    }

    /** Muro de escuela quitado durante un lanzamiento exento: jugador → (atributo, modificador). */
    private static final java.util.Map<UUID, Object[]> LIFTED = io.github.rpgclasses.server.SessionState.track(new java.util.HashMap<>());

    private static void liftSchoolWall(ServerPlayer player, String spellId) {
        io.redspace.ironsspellbooks.api.spells.AbstractSpell spell =
                io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell(new ResourceLocation(spellId));
        if (spell == null) return;
        ResourceLocation school = spell.getSchoolType().getId();
        if (StatEngine.schoolWall(player, school.toString()) < 1.0) return;
        Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(new ResourceLocation(school.getNamespace(), school.getPath() + "_spell_power"));
        AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
        if (instance == null) return;
        for (AttributeModifier m : java.util.List.copyOf(instance.getModifiers())) {
            if (m.getName().startsWith(StatEngine.MODIFIER_PREFIX + "school_wall")) {
                instance.removeModifier(m.getId());
                LIFTED.put(player.getUUID(), new Object[] {attribute, m});
                ACTIVE.add(player.getUUID());
                DebugLog.event(player, "conjuro", "{} se lanza sin el muro de su escuela ({})", spellId, school);
                return;
            }
        }
    }

    /** Fin del lanzamiento: el muro vuelve a aplicarse. */
    public static void end() {
        if (ACTIVE.isEmpty()) return;
        restoreSchoolWalls();
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        for (UUID id : ACTIVE) {
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
            Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(SPELL_POWER);
            AttributeInstance instance = player == null || attribute == null ? null : player.getAttribute(attribute);
            if (instance != null) {
                instance.removeModifier(MODIFIER_ID);
                instance.removeModifier(FIXED_ID);
            }
            Attribute school = FIXED_SCHOOL.get(id);
            AttributeInstance schoolInstance = player == null || school == null ? null : player.getAttribute(school);
            if (schoolInstance != null) schoolInstance.removeModifier(FIXED_SCHOOL_ID);
        }
        FIXED_SCHOOL.clear();
        ACTIVE.clear();
    }

    private static void restoreSchoolWalls() {
        if (LIFTED.isEmpty()) return;
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        for (java.util.Map.Entry<UUID, Object[]> e : LIFTED.entrySet()) {
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(e.getKey());
            if (player == null) continue;
            AttributeInstance instance = player.getAttribute((Attribute) e.getValue()[0]);
            AttributeModifier m = (AttributeModifier) e.getValue()[1];
            if (instance != null && instance.getModifier(m.getId()) == null) instance.addTransientModifier(m);
        }
        LIFTED.clear();
    }
}
