package io.github.rpgclasses.client.rogue;

import io.github.rpgclasses.content.DecoyEntity;
import io.github.rpgclasses.content.rogue.ShadowDouble;
import io.github.rpgclasses.network.Net;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Doble de Sombras (Ilusionista): agachado + golpe al aire (sin un enemigo ni un bloque en la mira, para no quitarte
 * la puñalada desde el sigilo ni impedirte picar) con un doble tuyo en el mundo manda el intercambio de sitio. El servidor comprueba que sea tu doble,
 * que no se haya usado y que tengas la subclase.
 */
public final class ShadowDoubleClient {
    private ShadowDoubleClient() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, ShadowDoubleClient::onAttack);
    }

    private static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isAttack() || mc.player == null || mc.level == null || !mc.player.isShiftKeyDown()) return;
        // Solo al aire: con una entidad en la mira es la puñalada, y con un bloque, picar (agachado, al borde de un
        // precipicio, es lo normal mientras el doble sigue vivo).
        if (mc.hitResult != null && mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.MISS) return;
        boolean hasDouble = !mc.level.getEntitiesOfClass(DecoyEntity.class, mc.player.getBoundingBox().inflate(48),
                d -> d.getClass() == DecoyEntity.class && d.getOwnerUuid().filter(mc.player.getUUID()::equals).isPresent()).isEmpty();
        if (!hasDouble) return;
        event.setCanceled(true);
        event.setSwingHand(true);
        Net.CHANNEL.sendToServer(new ShadowDouble.Swap());
    }
}
