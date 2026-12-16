package io.github.rpgclasses.api;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;

/**
 * Posted on the Forge event bus (server side) when the result of {@link ClassLevels} for a player may have changed:
 * a point is spent, a class or subclass is chosen or reset, a build is loaded, the secondary class changes.
 * Also posted once when the player's data is first computed after joining. Not cancellable.
 */
public class ClassLevelChangedEvent extends PlayerEvent {
    public ClassLevelChangedEvent(Player player) {
        super(player);
    }
}
