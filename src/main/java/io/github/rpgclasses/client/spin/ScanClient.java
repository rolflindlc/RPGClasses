package io.github.rpgclasses.client.spin;

import io.github.rpgclasses.spin.SpinSubclasses;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** Visión de Escaneo: los enemigos escaneados brillan a través de las paredes un momento (HealerGlowMixin). */
public final class ScanClient {
    private static final Map<Integer, Long> SEEN = new HashMap<>();

    private ScanClient() {
    }

    public static void onScan(SpinSubclasses.Scan msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long until = mc.level.getGameTime() + msg.ticks();
        SEEN.entrySet().removeIf(e -> e.getValue() < mc.level.getGameTime());
        for (int id : msg.ids()) SEEN.put(id, until);
    }

    public static boolean glows(Entity e) {
        if (SEEN.isEmpty()) return false;
        Long until = SEEN.get(e.getId());
        return until != null && e.level().getGameTime() <= until;
    }
}
