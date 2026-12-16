package io.github.rpgclasses.druid;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.rpgclasses.RpgClasses;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Qué mobs son formas del Druida y los números de cada forma.
 * <ul>
 *   <li><b>Lista cerrada:</b> solo vale una especie con fila en la tabla del datapack
 *       ({@code abilities/druid_beasts.json}), que exista en el pack y que no esté en el tag {@code druid/forbidden}.
 *       Un datapack puede añadir o quitar filas.</li>
 *   <li><b>Rango</b> ({@code tier}, 1-4): pide nivel ({@code tierN_level} de Forma Salvaje; el I, ninguno), da los
 *       puntos de conocimiento (tantos como el rango) y el maná ({@code tierN_mana}, más caro si vuela o es acuática).
 *       La fila puede fijar {@code points} y {@code mana}.</li>
 *   <li>Lo que falte en la fila sale de los atributos del mob (solo como respaldo para filas de datapacks).</li>
 * </ul>
 * Funciona en los dos lados (el cliente lo usa para la pantalla del bestiario).
 */
public final class Beasts {
    public static final TagKey<EntityType<?>> FORBIDDEN = TagKey.create(Registries.ENTITY_TYPE, RpgClasses.id("druid/forbidden"));
    private static final Set<MobCategory> WATER = Set.of(MobCategory.WATER_CREATURE, MobCategory.WATER_AMBIENT,
            MobCategory.UNDERGROUND_WATER_CREATURE);

    /**
     * Números de una forma (sin las mejoras del jugador). {@code power}: lo fuerte que es (decide puntos y maná).
     * {@code points}: conocimiento que pide. {@code mana}: maná base antes de ramas y perks. {@code tier}: rango (1-4).
     * {@code role}: papel de la forma (tank, damage, mobility, scout, control, support, aquatic, flying).
     */
    public record Info(String id, EntityType<?> type, double health, double damage, double armor, double speed,
                       double attackSpeed, double jump, double knockbackResistance, boolean flying, boolean aquatic,
                       boolean amphibious, String ability, List<String> passives, double power, int points, double mana,
                       int tier, String role) {
        public boolean breathesWater() {
            return aquatic || amphibious;
        }

        public boolean hasPassive(String p) {
            return passives.contains(p);
        }
    }

    private static final Map<String, Info> SERVER_CACHE = new HashMap<>();
    private static final Map<String, Info> CLIENT_CACHE = new HashMap<>();
    private static final Map<String, Float> EYE_RATIO = new HashMap<>();
    private static Object serverTable, clientTable;

    private Beasts() {}

    public static EntityType<?> type(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !ForgeRegistries.ENTITY_TYPES.containsKey(rl)) return null;
        return ForgeRegistries.ENTITY_TYPES.getValue(rl);
    }

    public static String id(EntityType<?> type) {
        ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(type);
        return rl == null ? "" : rl.toString();
    }

    public static Component name(String id) {
        EntityType<?> type = type(id);
        return type == null ? Component.translatable("druid.rites_and_paths.unknown_species") : type.getDescription();
    }

    // ------------------------------------------------------------------ ¿vale?

    /** ¿Es una de las formas de la lista cerrada (fila en la tabla, existe en el pack y no está vetada)? */
    public static boolean eligible(EntityType<?> type, boolean client) {
        if (type == null || type == EntityType.PLAYER || !DefaultAttributes.hasSupplier(type)) return false;
        if (type.is(FORBIDDEN)) return false;
        JsonObject table = table(client);
        return table.has("beasts") && table.get("beasts").isJsonObject() && table.getAsJsonObject("beasts").has(id(type));
    }

    /** Todas las formas de la lista cerrada que existen en este pack, en el orden de la tabla. */
    public static List<String> all(boolean client) {
        JsonObject table = table(client);
        List<String> out = new ArrayList<>();
        if (!table.has("beasts") || !table.get("beasts").isJsonObject()) return out;
        for (String id : table.getAsJsonObject("beasts").keySet()) {
            if (eligible(type(id), client)) out.add(id);
        }
        return out;
    }

    public static boolean eligible(Entity e) {
        return e instanceof LivingEntity && !(e instanceof Player) && eligible(e.getType(), e.level().isClientSide);
    }

    // ------------------------------------------------------------------ números

    private static JsonObject table(boolean client) {
        JsonObject params = Druid.params(Druid.BEASTS, client);
        // La tabla cambia con /reload: si el objeto es otro, se vacía la caché.
        if (client) {
            if (clientTable != params) {
                clientTable = params;
                CLIENT_CACHE.clear();
            }
        } else if (serverTable != params) {
            serverTable = params;
            SERVER_CACHE.clear();
        }
        return params;
    }

    /** Parámetros de una habilidad especial de bestia (vacío si no existe). */
    public static JsonObject abilityParams(String ability, boolean client) {
        JsonObject all = table(client).has("abilities") ? table(client).getAsJsonObject("abilities") : new JsonObject();
        return ability != null && all.has(ability) && all.get(ability).isJsonObject() ? all.getAsJsonObject(ability) : new JsonObject();
    }

    public static Info info(String id, boolean client) {
        return info(type(id), client);
    }

    public static Info info(EntityType<?> type, boolean client) {
        if (type == null || !DefaultAttributes.hasSupplier(type)) return null;
        JsonObject table = table(client);
        Map<String, Info> cache = client ? CLIENT_CACHE : SERVER_CACHE;
        String id = id(type);
        Info cached = cache.get(id);
        if (cached != null) return cached;
        JsonObject beasts = table.has("beasts") && table.get("beasts").isJsonObject() ? table.getAsJsonObject("beasts") : new JsonObject();
        JsonObject row = beasts.has(id) && beasts.get(id).isJsonObject() ? beasts.getAsJsonObject(id) : new JsonObject();
        @SuppressWarnings("unchecked")
        AttributeSupplier attrs = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
        MobCategory cat = type.getCategory();

        // Fila de la lista cerrada (con rango): todo a mano; lo que no ponga vale 0, no, o x1. Solo las filas antiguas de
        // datapacks (sin rango) completan lo que falta con los atributos del mob.
        boolean manual = row.has("tier");
        double health = num(row, "health", base(attrs, Attributes.MAX_HEALTH, 10));
        double damage = num(row, "damage", base(attrs, Attributes.ATTACK_DAMAGE, 1));
        double armor = num(row, "armor", manual ? 0 : base(attrs, Attributes.ARMOR, 0));
        boolean flying = bool(row, "flying", !manual && (cat == MobCategory.AMBIENT || attrs.hasAttribute(Attributes.FLYING_SPEED)));
        boolean aquatic = bool(row, "aquatic", !manual && WATER.contains(cat));
        boolean amphibious = bool(row, "amphibious", !manual && cat == MobCategory.AXOLOTLS);
        double minSpeed = Druid.number(Druid.WILD_SHAPE, "form_min_speed", .5, client);
        double maxSpeed = Druid.number(Druid.WILD_SHAPE, "form_max_speed", 1.6, client);
        double walk = base(attrs, Attributes.MOVEMENT_SPEED, .25);
        // Los mobs se mueven con la velocidad al cuadrado (entrada × velocidad); el jugador, con la velocidad tal cual.
        double speed = num(row, "speed", manual || flying || aquatic ? 1.0 : Math.max(minSpeed, Math.min(maxSpeed, walk * walk * 16)));
        double attackSpeed = num(row, "attack_speed", Druid.number(Druid.WILD_SHAPE, "form_attack_speed", 1.6, client));
        double jump = num(row, "jump", 0);
        double kb = num(row, "knockback_resistance", manual ? 0 : base(attrs, Attributes.KNOCKBACK_RESISTANCE, 0));
        String ability = row.has("ability") ? row.get("ability").getAsString() : null;
        List<String> passives = new ArrayList<>();
        if (row.has("passives") && row.get("passives").isJsonArray()) {
            for (JsonElement e : row.getAsJsonArray("passives")) passives.add(e.getAsString());
        }
        double power = health + Druid.number(Druid.WILD_SHAPE, "damage_weight", 3, client) * damage;
        int tier = Math.max(1, Math.min(4, (int) num(row, "tier", 1)));
        String role = row.has("role") && row.get("role").isJsonPrimitive() ? row.get("role").getAsString() : "";
        int points = (int) Math.max(1, num(row, "points", tier));
        double mana = row.has("mana") ? row.get("mana").getAsDouble() : tierMana(tier, flying, aquatic && !amphibious, client);
        Info info = new Info(id, type, Math.max(1, health), Math.max(0, damage), Math.max(0, armor), speed, Math.max(.2, attackSpeed),
                jump, Math.max(0, Math.min(1, kb)), flying, aquatic, amphibious, ability, List.copyOf(passives), power, points, mana,
                tier, role);
        cache.put(id, info);
        return info;
    }

    /** Maná de una forma de ese rango ({@code tierN_mana}), más caro si vuela o es acuática. */
    private static double tierMana(int tier, boolean flying, boolean aquatic, boolean client) {
        double[] fallback = {20, 35, 55, 80};
        double mana = Druid.number(Druid.WILD_SHAPE, "tier" + tier + "_mana", fallback[tier - 1], client);
        if (flying) mana *= 1 + Druid.number(Druid.WILD_SHAPE, "flying_cost", .25, client);
        if (aquatic) mana *= 1 + Druid.number(Druid.WILD_SHAPE, "aquatic_cost", .25, client);
        return mana;
    }

    /** Nivel Total que pide una forma de ese rango (el rango I, ninguno). */
    public static int tierLevel(int tier, boolean client) {
        if (tier <= 1) return 0;
        double[] fallback = {0, 10, 20, 30};
        return (int) Druid.number(Druid.WILD_SHAPE, "tier" + tier + "_level", fallback[Math.min(4, tier) - 1], client);
    }

    /** Rango en números romanos (I-IV). */
    public static String roman(int tier) {
        return switch (tier) {
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            default -> "I";
        };
    }

    private static double manaFor(double power, boolean flying, boolean aquatic, boolean client) {
        double mana = Druid.number(Druid.WILD_SHAPE, "mana_base", 15, client) + Druid.number(Druid.WILD_SHAPE, "mana_per_power", 1.5, client) * power;
        if (flying) mana *= 1 + Druid.number(Druid.WILD_SHAPE, "flying_cost", .25, client);
        if (aquatic) mana *= 1 + Druid.number(Druid.WILD_SHAPE, "aquatic_cost", .25, client);
        return mana;
    }

    /**
     * Quimera (adenda, 6.3): vida, armadura y tamaño del torso; daño de la cabeza; movimiento (velocidad, salto, vuelo,
     * agua) de las patas; habilidad especial del instinto. Rasgos: los de las patas y los del instinto. Su poder es la
     * suma del de las cuatro partes (propuesta, [MEDIR]); su rango, el más alto de las cuatro.
     */
    public static Info chimera(FormSpec.Chimera c, boolean client) {
        Info head = info(c.head(), client), torso = info(c.torso(), client), legs = info(c.legs(), client), inst = info(c.instinct(), client);
        if (head == null || torso == null || legs == null || inst == null) return null;
        Set<String> passives = new LinkedHashSet<>(legs.passives());
        passives.addAll(inst.passives());
        double power = head.power() + torso.power() + legs.power() + inst.power();
        double mana = manaFor(power, legs.flying(), legs.aquatic() && !legs.amphibious(), client);
        int tier = Math.max(Math.max(head.tier(), torso.tier()), Math.max(legs.tier(), inst.tier()));
        return new Info(torso.id(), torso.type(), torso.health(), head.damage(), torso.armor(), legs.speed(), legs.attackSpeed(),
                legs.jump(), torso.knockbackResistance(), legs.flying(), legs.aquatic(), legs.amphibious(), inst.ability(),
                List.copyOf(passives), power, 0, mana, tier, torso.role());
    }

    public static Info info(FormSpec spec, boolean client) {
        if (spec == null) return null;
        return spec.isChimera() ? chimera(spec.chimera, client) : info(spec.type, client);
    }

    private static double base(AttributeSupplier attrs, Attribute attribute, double fallback) {
        return attrs.hasAttribute(attribute) ? attrs.getBaseValue(attribute) : fallback;
    }

    private static double num(JsonObject row, String key, double fallback) {
        return row.has(key) && row.get(key).isJsonPrimitive() ? row.get(key).getAsDouble() : fallback;
    }

    private static boolean bool(JsonObject row, String key, boolean fallback) {
        return row.has(key) && row.get(key).isJsonPrimitive() ? row.get(key).getAsBoolean() : fallback;
    }

    /** Lista del JSON (para los rasgos de las bestias de mods sin entrada). */
    static List<String> strings(JsonArray a) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : a) out.add(e.getAsString());
        return out;
    }

    /** ¿Tiene el nivel que pide el rango de la forma? */
    public static boolean tierUnlocked(Player p, Info info) {
        return info != null && Druid.totalLevel(p) >= tierLevel(info.tier(), p.level().isClientSide);
    }

    /**
     * ¿Se anima el cuerpo de la forma con su propio tic? Por defecto solo los mobs de otros mods (sus modelos se animan
     * desde el tic del mob); la fila puede fijarlo con {@code "tick_body"}.
     */
    public static boolean tickBody(String id, boolean client) {
        JsonObject r = row(id, client);
        if (r.has("tick_body") && r.get("tick_body").isJsonPrimitive()) return r.get("tick_body").getAsBoolean();
        return !id.startsWith("minecraft:");
    }

    /** Fila de la especie en la tabla de bestias (vacía si no tiene). */
    static JsonObject row(String id, boolean client) {
        JsonObject table = table(client);
        JsonObject beasts = table.has("beasts") && table.get("beasts").isJsonObject() ? table.getAsJsonObject("beasts") : new JsonObject();
        return id != null && beasts.has(id) && beasts.get(id).isJsonObject() ? beasts.getAsJsonObject(id) : new JsonObject();
    }

    /**
     * Alcance del golpe de la forma, según el tamaño de la especie: el del jugador ({@code reach_base}, 3 bloques) para
     * un cuerpo como el suyo (0,6 de ancho) y crece o baja con la raíz del tamaño (ancho, o media altura si es más),
     * entre {@code reach_min} y {@code reach_max}. Gallina ≈ 2,4; lobo 3; vaca ≈ 3,7; araña o golem ≈ 4,6. La fila de
     * la especie puede fijarlo con {@code "reach"}.
     */
    public static double reach(EntityType<?> type, boolean client) {
        if (type == null) return Druid.number(Druid.WILD_SHAPE, "reach_base", 3, client);
        JsonObject r = row(id(type), client);
        if (r.has("reach") && r.get("reach").isJsonPrimitive()) return r.get("reach").getAsDouble();
        net.minecraft.world.entity.EntityDimensions dims = type.getDimensions();
        double size = Math.max(.1, Math.max(dims.width, dims.height * .5));
        double base = Druid.number(Druid.WILD_SHAPE, "reach_base", 3, client);
        double reach = base * Math.sqrt(size / .6);
        return Math.max(Druid.number(Druid.WILD_SHAPE, "reach_min", 1.5, client), Math.min(Druid.number(Druid.WILD_SHAPE, "reach_max", 6, client), reach));
    }

    /** Animación de ataque fijada en la fila de la especie ({@code "attack_anim"}: native, arms, head, none), o "". */
    public static String attackAnim(String id, boolean client) {
        JsonObject r = row(id, client);
        return r.has("attack_anim") && r.get("attack_anim").isJsonPrimitive() ? r.get("attack_anim").getAsString() : "";
    }

    // ------------------------------------------------------------------ cuerpo

    /**
     * Altura de los ojos de la especie respecto a su altura (se mide creando una entidad sin añadirla al mundo, una
     * vez por especie). 0,85 si no se puede.
     */
    public static float eyeRatio(EntityType<?> type, Level level) {
        String id = id(type);
        Float r = EYE_RATIO.get(id);
        if (r != null) return r;
        float ratio = .85f;
        try {
            Entity e = type.create(level);
            if (e != null && e.getBbHeight() > 0) ratio = Math.max(.2f, Math.min(1f, e.getEyeHeight() / e.getBbHeight()));
        } catch (RuntimeException | LinkageError ex) {
            RpgClasses.LOGGER.debug("[rites_and_paths] No se pudo medir la altura de ojos de {}", id, ex);
        }
        EYE_RATIO.put(id, ratio);
        return ratio;
    }

    // ------------------------------------------------------------------ con las mejoras del jugador

    /** Nivel Total del jugador × {@code level_scaling} (+2 % por nivel: +80 % en el 40). */
    private static double levelBonus(Player p) {
        return Druid.totalLevel(p) * Druid.number(Druid.WILD_SHAPE, "level_scaling", .02, p.level().isClientSide);
    }

    /** Multiplicador de la vida de las formas. */
    public static double healthFactor(Player p) {
        double perLevel = Druid.number(Druid.WILD_SHAPE, "health_level_scaling",
                Druid.number(Druid.WILD_SHAPE, "level_scaling", .02, p.level().isClientSide), p.level().isClientSide);
        double f = 1 + Druid.totalLevel(p) * perLevel // rev. 2.22: la vida escala aparte (+1 %/nivel, ×1,4 al 40)
                + Druid.mech(p, Druid.FEROCITY, "form_health", 0)
                + Druid.mech(p, Druid.HUNTER, "form_health", 0) + Druid.mech(p, Druid.COLOSSUS, "form_health", 0)
                + Druid.mech(p, Druid.BODY_SAP, "form_health", 0)
                + Druid.mech(p, Druid.RICH_FORM, "stats", 0) + Druid.mech(p, Druid.SUPERNATURAL, "stats", 0);
        return Math.max(.1, f);
    }

    /** Multiplicador del daño de las formas. */
    public static double damageFactor(Player p) {
        double f = 1 + levelBonus(p)
                + Druid.mech(p, Druid.FEROCITY, "form_damage", 0)
                + Druid.mech(p, Druid.HUNTER, "form_damage", 0) + Druid.mech(p, Druid.COLOSSUS, "form_damage", 0)
                + Druid.mech(p, Druid.RICH_FORM, "stats", 0) + Druid.mech(p, Druid.SUPERNATURAL, "stats", 0);
        return Math.max(.1, f);
    }

    /** Maná que cuesta transformarse (y que se reserva mientras dura la forma, salvo en el Círculo de la Luna). */
    public static int manaCost(Player p, Info info) {
        double cost = info.mana() * (1 + Druid.mech(p, Druid.WILD_RESERVE, "cost", 0))
                * (1 + Druid.mech(p, Druid.CHEAP_FORM, "cost", 0)) * (1 + Druid.mech(p, Druid.RICH_FORM, "cost", 0));
        return (int) Math.max(1, Math.round(cost));
    }

    /** Puntos de conocimiento que pide una especie a este jugador (Saber lleno: uno menos; mínimo 1). */
    public static int requiredPoints(Player p, Info info) {
        return Math.max(1, info.points() - (int) Math.round(Druid.mech(p, Druid.LORE, "points_reduction", 0)));
    }

    /** ¿Conoce bien la especie (puede transformarse en ella)? */
    public static boolean known(Player p, String species) {
        Info info = info(species, p.level().isClientSide);
        return info != null && Bestiary.points(Druid.data(p), species) >= requiredPoints(p, info);
    }
}
