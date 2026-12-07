package io.github.rpgclasses.client;

import io.github.rpgclasses.network.Packets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;

/**
 * Escondite del Francotirador (revisión de balance del 07-12-2026): el nombre de un jugador escondido no se dibuja.
 * El servidor manda {@link Packets.HiddenName} al esconderse (y cada segundo); si el aviso de salir se pierde, la entrada
 * caduca sola.
 */
public final class HiddenNameClient {
    /** Id de entidad del jugador -> tick de juego hasta el que su nombre está oculto. */
    private static final Map<Integer, Long> HIDDEN = new HashMap<>();

    private HiddenNameClient() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(HiddenNameClient::onNameTag);
    }

    public static void onPacket(Packets.HiddenName msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (msg.ticks() <= 0) HIDDEN.remove(msg.id());
        else HIDDEN.put(msg.id(), mc.level.getGameTime() + msg.ticks());
    }

    public static void clear() {
        HIDDEN.clear();
    }

    private static void onNameTag(RenderNameTagEvent event) {
        if (HIDDEN.isEmpty() || !(event.getEntity() instanceof Player player)) return;
        Long until = HIDDEN.get(player.getId());
        if (until == null) return;
        if (player.level().getGameTime() > until) {
            HIDDEN.remove(player.getId());
            return;
        }
        event.setResult(Event.Result.DENY);
    }
}
