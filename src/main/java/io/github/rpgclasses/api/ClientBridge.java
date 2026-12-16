package io.github.rpgclasses.api;

import io.github.rpgclasses.client.ClientHandlers;
import io.github.rpgclasses.player.PlayerClassData;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/** Client-only access, kept in its own class so the dedicated server never loads client classes. */
final class ClientBridge {
    private ClientBridge() {}

    static PlayerClassData dataOf(Player player) {
        return player == Minecraft.getInstance().player ? ClientHandlers.LOCAL_DATA : null;
    }
}
