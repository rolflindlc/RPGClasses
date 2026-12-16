package io.github.rpgclasses.server;

import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.api.ClassLevelChangedEvent;
import io.github.rpgclasses.api.ClassLevels;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Posts {@link ClassLevelChangedEvent} when what {@link ClassLevels} reports for a player changes. */
final class ClassLevelNotifier {
    private static final Map<UUID, String> LAST = SessionState.track(new HashMap<>());

    private ClassLevelNotifier() {}

    static void check(ServerPlayer player) {
        if (player instanceof FakePlayer) return;
        String sig = ClassLevels.getPrimaryClass(player) + "=" + ClassLevels.getPrimaryLevel(player) + "|"
                + ClassLevels.getSecondaryClass(player) + "=" + ClassLevels.getSecondaryLevel(player);
        if (sig.equals(LAST.put(player.getUUID(), sig))) return;
        try {
            MinecraftForge.EVENT_BUS.post(new ClassLevelChangedEvent(player));
        } catch (RuntimeException e) {
            RpgClasses.LOGGER.warn("[rites_and_paths] A ClassLevelChangedEvent listener failed", e);
        }
    }
}
