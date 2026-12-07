package io.github.rpgclasses.compat.irons;

import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Fervor del Clérigo (revisión de balance del 07-12-2026; rama {@code divine_reserve}, antes Reserva Divina, que era la
 * Reserva del Mago con otro número). Cada segundo cuenta los aliados heridos (vida por debajo de {@code injured_below},
 * 75 %) a {@code radius} (16) bloques, hasta {@code max_injured} (4), y sube la regeneración de maná
 * {@code regen_per_ally} (+8 % con la rama llena) por cada uno. La fe se alimenta de la necesidad.
 */
public final class Fervor {
    public static final String MECH = "fervor";
    private static final UUID REGEN_ID = UUID.fromString("2e7c4b19-5fa8-4d63-b0c2-8a91e6d3f704");
    /** Jugadores con el modificador puesto (para quitarlo si pierden la rama). */
    private static final Set<UUID> BOOSTED = SessionState.track(new HashSet<>());

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 0) return;
        MinecraftServer server = event.getServer();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ActiveMechanic m = MechanicService.find(p, MECH);
            if (m != null && p.isAlive()) update(p, m);
        }
        for (Iterator<UUID> it = BOOSTED.iterator(); it.hasNext(); ) {
            ServerPlayer p = server.getPlayerList().getPlayer(it.next());
            if (p == null) {
                it.remove();
            } else if (MechanicService.find(p, MECH) == null || !p.isAlive()) {
                set(p, 0);
                it.remove();
            }
        }
    }

    private static void update(ServerPlayer player, ActiveMechanic m) {
        double radius = m.number("radius", 16), below = m.number("injured_below", 0.75);
        int max = (int) Math.round(m.number("max_injured", 4));
        int injured = 0;
        for (LivingEntity ally : Allies.alliesAround(player, radius, false)) {
            if (ally.getHealth() < ally.getMaxHealth() * below && ++injured >= max) break;
        }
        set(player, injured * m.number("regen_per_ally", 0.08));
        if (injured > 0) BOOSTED.add(player.getUUID());
    }

    private static void set(ServerPlayer player, double amount) {
        AttributeInstance regen = player.getAttribute(AttributeRegistry.MANA_REGEN.get());
        if (regen == null) return;
        AttributeModifier current = regen.getModifier(REGEN_ID);
        if (current != null && Math.abs(current.getAmount() - amount) < 1.0E-6) return;
        regen.removeModifier(REGEN_ID);
        if (amount > 0) {
            regen.addTransientModifier(new AttributeModifier(REGEN_ID, "rites_and_paths fervor", amount, AttributeModifier.Operation.MULTIPLY_BASE));
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BOOSTED.remove(event.getEntity().getUUID());
    }
}
