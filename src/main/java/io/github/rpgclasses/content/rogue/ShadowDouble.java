package io.github.rpgclasses.content.rogue;

import io.github.rpgclasses.content.DecoyEntity;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Doble de Sombras (Ilusionista de Sombras, adenda de subclases del 29-11-2026, 2.1): el clon de
 * {@link DecoyEntity#configure}. Aquí, el intercambio de sitio (agachado + golpe, una vez por doble) y el crítico por la
 * espalda asegurado contra quien persigue al doble (el primer golpe a cada uno).
 */
public final class ShadowDouble {
    public static final String MECH = "shadow_double";
    private static final Map<UUID, Integer> DOUBLES = SessionState.track(new HashMap<>());

    private ShadowDouble() {
    }

    public static void track(ServerPlayer owner, DecoyEntity decoy) {
        DOUBLES.put(owner.getUUID(), decoy.getId());
    }

    private static DecoyEntity of(ServerPlayer owner) {
        Integer id = DOUBLES.get(owner.getUUID());
        if (id == null) return null;
        if (owner.level().getEntity(id) instanceof DecoyEntity d && d.isAlive() && d.isShadowDouble()) return d;
        DOUBLES.remove(owner.getUUID());
        return null;
    }

    /**
     * ¿{@code target} va a por el Doble de {@code attacker} y aún no ha recibido su crítico? Entonces este golpe es un
     * crítico por la espalda asegurado (solo el primero a cada perseguidor: revisión de balance del 29-11-2026). Se
     * llama una vez por golpe, al decidir el crítico, y gasta el crítico de ese objetivo.
     */
    public static boolean distracted(ServerPlayer attacker, LivingEntity target) {
        if (!(target instanceof Mob mob) || !(mob.getTarget() instanceof DecoyEntity d) || !d.isShadowDouble()) return false;
        if (d.getOwnerUuid().filter(attacker.getUUID()::equals).isEmpty() || !MechanicService.has(attacker, MECH)) return false;
        return d.backstabbed.add(target.getId());
    }

    /** Agachado + golpe: cambias el sitio con tu doble (una vez por doble, a ≤48 bloques). */
    static void swap(ServerPlayer p) {
        DecoyEntity d = of(p);
        if (d == null || d.swapped || d.distanceToSqr(p) > 48 * 48 || !MechanicService.has(p, MECH)) return;
        d.swapped = true;
        Vec3 mine = p.position(), his = d.position();
        float myYaw = p.getYRot();
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.LARGE_SMOKE, mine.x, mine.y + 1, mine.z, 15, 0.3, 0.5, 0.3, 0.02);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, his.x, his.y + 1, his.z, 15, 0.3, 0.5, 0.3, 0.02);
        p.teleportTo(level, his.x, his.y, his.z, d.getYRot(), p.getXRot());
        d.moveTo(mine.x, mine.y, mine.z, myYaw, 0);
        level.playSound(null, his.x, his.y, his.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1f, 1f);
    }

    // ------------------------------------------------------------------ red

    public static int register(SimpleChannel channel, int id) {
        channel.messageBuilder(Swap.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Swap::encode).decoder(Swap::decode).consumerMainThread(Swap::handle).add();
        return id;
    }

    /** Cliente → servidor: agachado + golpe con un doble tuyo en el mundo. */
    public record Swap() {
        public void encode(FriendlyByteBuf buf) {
        }

        public static Swap decode(FriendlyByteBuf buf) {
            return new Swap();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) swap(sender);
        }
    }
}
