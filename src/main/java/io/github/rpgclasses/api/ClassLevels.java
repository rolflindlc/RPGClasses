package io.github.rpgclasses.api;

import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import net.minecraft.world.entity.player.Player;

/**
 * Public, stable, read-only API to query a player's class levels (meant for KubeJS / Rhino scripts).
 * Only simple types are used (String, int, boolean, Player). It holds no state, never throws for a null player
 * or missing data, does no reflection and does no per-tick work.
 *
 * <p>Works on both sides: on the server it reads the player's data; on the client it reads the data the server
 * already syncs for the local player (for other players on the client it returns 0 / null).
 *
 * <p>Class ids may be written with or without the namespace: {@code "mage"} and {@code "rites_and_paths:mage"} are the same.
 * Levels: primary class = total class level (branch points + subclass levels, max 40); secondary class = 0..10.
 */
public final class ClassLevels {
    private ClassLevels() {}

    /** Level of the player in the given class (the higher one if it is both primary and secondary); 0 if none. */
    public static int getLevel(Player player, String classId) {
        return levelOf(dataOf(player), classId);
    }

    /** {@code getLevel(player, classId) >= level}. */
    public static boolean meets(Player player, String classId, int level) {
        return getLevel(player, classId) >= level;
    }

    /** Total level of the primary class, 0 if none. */
    public static int getPrimaryLevel(Player player) {
        ProgressState s = dataOf(player);
        return s == null || s.classId == null ? 0 : s.totalLevel();
    }

    /** Primary class id (with namespace, e.g. {@code rites_and_paths:mage}), or null. */
    public static String getPrimaryClass(Player player) {
        ProgressState s = dataOf(player);
        return s == null ? null : s.classId;
    }

    /** Level (0..10) of the secondary class, 0 if none. */
    public static int getSecondaryLevel(Player player) {
        ProgressState s = dataOf(player);
        return s == null || s.secondaryClassId == null ? 0 : s.secondaryLevel;
    }

    /** Secondary class id, or null. */
    public static String getSecondaryClass(Player player) {
        ProgressState s = dataOf(player);
        return s == null ? null : s.secondaryClassId;
    }

    // ------------------------------------------------------------------ internals

    /** Pure logic, testable without Minecraft. */
    static int levelOf(ProgressState s, String classId) {
        if (s == null || classId == null) return 0;
        String id = normalize(classId);
        int level = 0;
        if (s.classId != null && s.classId.equals(id)) level = s.totalLevel();
        if (s.secondaryClassId != null && s.secondaryClassId.equals(id)) level = Math.max(level, s.secondaryLevel);
        return level;
    }

    static String normalize(String classId) {
        String id = classId.trim().toLowerCase(java.util.Locale.ROOT);
        return id.indexOf(':') < 0 ? Ids.NS + ":" + id : id;
    }

    private static ProgressState dataOf(Player player) {
        if (player == null) return null;
        PlayerClassData data = player.level().isClientSide ? ClientBridge.dataOf(player) : PlayerClassDataProvider.get(player);
        return data == null ? null : data.state;
    }
}
