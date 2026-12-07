package io.github.rpgclasses.content.barbarian;

import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.DebugLog;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Frenesí del Berserker Suicida (revisión de balance del 07-12-2026; sustituye al +15 % de daño y a la Última Furia
 * Inmortal, que repetía la idea de no morir del Indestructible).
 * <p>
 * Cada muerte (un enemigo, no un aliado) suma una carga hasta {@code max_stacks} (5) y renueva la ventana de
 * {@code window_seconds} (5 s); si pasa la ventana sin matar, el Frenesí acaba entero. Por carga:
 * +{@code attack_speed_per_stack} (6 %) de velocidad de ataque y {@code lifesteal_per_stack} (2 %) de robo de vida en tus
 * golpes cuerpo a cuerpo. Mientras dura no puedes bloquear con escudo ni comer. El efecto {@link ModEffects#FRENZY} es
 * solo el icono (nivel = cargas); la velocidad es un modificador propio.
 */
public final class Frenzy {
    public static final String MECH = "frenzy";
    private static final UUID SPEED_ID = UUID.fromString("c3f19a52-6d4e-4b87-a0e1-7b2d95c4f816");

    private record State(int stacks, long until) {}
    private static final Map<UUID, State> STATES = SessionState.track(new HashMap<>());

    /** ¿Está en Frenesí ahora mismo? */
    public static boolean active(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        return st != null && player.level().getGameTime() <= st.until();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onKill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        LivingEntity victim = event.getEntity();
        if (victim == player || victim instanceof ArmorStand || Allies.isAlly(player, victim)) return;
        ActiveMechanic m = MechanicService.find(player, MECH);
        if (m == null) return;
        long now = player.level().getGameTime();
        State old = STATES.get(player.getUUID());
        int max = Math.max(1, (int) Math.round(m.number("max_stacks", 5)));
        int stacks = old == null || now > old.until() ? 1 : Math.min(max, old.stacks() + 1);
        int window = (int) Math.round(m.number("window_seconds", 5) * 20);
        STATES.put(player.getUUID(), new State(stacks, now + window));
        apply(player, m, stacks, window);
        DebugLog.event(player, "subclase", "Frenesí: {} cargas", stacks);
    }

    private static void apply(ServerPlayer player, ActiveMechanic m, int stacks, int window) {
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_ID);
            speed.addTransientModifier(new AttributeModifier(SPEED_ID, "rites_and_paths frenzy",
                    stacks * m.number("attack_speed_per_stack", 0.06), AttributeModifier.Operation.MULTIPLY_BASE));
        }
        player.removeEffect(ModEffects.FRENZY.get()); // el nivel puede bajar o quedarse: se pone de nuevo
        player.addEffect(new MobEffectInstance(ModEffects.FRENZY.get(), window, stacks - 1, false, false, true));
        if (player.isBlocking()) player.stopUsingItem();
        player.serverLevel().sendParticles(ParticleTypes.ANGRY_VILLAGER, player.getX(), player.getY() + 1.8, player.getZ(), 2 + stacks, 0.4, 0.2, 0.4, 0);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS,
                0.4f, 1.2f + stacks * 0.1f);
    }

    /** Quita la velocidad y el icono (el estado lo quita quien llama). */
    private static void end(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed != null) speed.removeModifier(SPEED_ID);
        player.removeEffect(ModEffects.FRENZY.get());
    }

    /** Robo de vida por carga en los golpes cuerpo a cuerpo (tras armadura). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDamage(LivingDamageEvent event) {
        if (STATES.isEmpty() || event.getAmount() <= 0) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || event.getSource().getDirectEntity() != player) return;
        State st = STATES.get(player.getUUID());
        ActiveMechanic m = st == null || !active(player) ? null : MechanicService.find(player, MECH);
        if (m == null || event.getEntity() == player) return;
        float heal = (float) (Math.min(event.getAmount(), event.getEntity().getHealth()) * st.stacks() * m.number("lifesteal_per_stack", 0.02));
        if (heal > 0) player.heal(heal);
    }

    /** Ni escudo ni comida durante el Frenesí. */
    @SubscribeEvent
    public void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(player)) return;
        ItemStack stack = event.getItem();
        if (stack.canPerformAction(ToolActions.SHIELD_BLOCK) || stack.getUseAnimation() == UseAnim.EAT) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.frenzy.blocked"), true);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STATES.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, State> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                it.remove();
            } else if (!p.isAlive() || p.level().getGameTime() > e.getValue().until()) {
                it.remove();
                end(p);
            }
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && STATES.remove(p.getUUID()) != null) end(p);
    }
}
