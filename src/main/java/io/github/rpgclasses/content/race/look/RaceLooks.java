package io.github.rpgclasses.content.race.look;

import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Servidor de los rasgos visuales de raza: guarda la personalización de cada jugador (en sus datos persistentes, por
 * raza) y se la manda, con su raza y subraza, a quien lo ve. El cliente no conoce la raza de los demás jugadores por
 * otra vía. Se reenvía al entrar, al reaparecer, al cambiar de dimensión, al empezar a verlo y cuando cambia su raza o
 * subraza (un administrador o la elección inicial).
 */
public final class RaceLooks {
    private static final String TAG = "rites_and_paths_race_look";
    /** Raza y subraza enviadas por última vez a cada jugador conectado (para detectar cambios). */
    private static final Map<UUID, String> SENT = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    public static int register(SimpleChannel channel, int id) {
        channel.messageBuilder(Sync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Sync::encode).decoder(Sync::decode).consumerMainThread(Sync::handle).add();
        channel.messageBuilder(Update.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Update::encode).decoder(Update::decode).consumerMainThread(Update::handle).add();
        channel.messageBuilder(Form.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Form::encode).decoder(Form::decode).consumerMainThread(Form::handle).add();
        return id;
    }

    // ------------------------------------------------------------------ datos

    /** Ruta de la raza sin espacio de nombres ("rites_and_paths:elf" → "elf"), o "" sin raza. */
    public static String path(String id) {
        if (id == null) return "";
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    private static String[] raceOf(ServerPlayer p) {
        PlayerClassData data = PlayerClassDataProvider.get(p);
        if (data == null) return new String[]{"", ""};
        return new String[]{path(data.state.raceId), data.state.subraceId == null ? "" : data.state.subraceId};
    }

    public static RaceLook get(ServerPlayer p, String race) {
        CompoundTag root = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(TAG);
        return RaceLook.load(root.getCompound(race));
    }

    private static void put(ServerPlayer p, String race, RaceLook look) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag root = persisted.getCompound(TAG);
        CompoundTag saved = look.save();
        if (saved.isEmpty()) root.remove(race);
        else root.put(race, saved);
        persisted.put(TAG, root);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private static Sync packet(ServerPlayer p) {
        String[] r = raceOf(p);
        return new Sync(p.getUUID(), r[0], r[1], r[0].isEmpty() ? new CompoundTag() : get(p, r[0]).save());
    }

    /** A él y a todos los que lo ven. */
    public static void broadcast(ServerPlayer p) {
        String[] r = raceOf(p);
        SENT.put(p.getUUID(), r[0] + "|" + r[1]);
        io.github.rpgclasses.network.Net.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p));
    }

    /** Transformación Celestial del Aasimar: empieza o termina (sus alas son una ranura que solo se ve mientras dura). */
    public static void setForm(ServerPlayer p, boolean active) {
        io.github.rpgclasses.network.Net.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new Form(p.getUUID(), active));
    }

    // ------------------------------------------------------------------ eventos

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)) broadcast(p);
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)) broadcast(p);
    }

    @SubscribeEvent
    public void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)) broadcast(p);
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer owner && !(owner instanceof FakePlayer)
                && event.getEntity() instanceof ServerPlayer viewer) {
            io.github.rpgclasses.network.Net.toPlayer(viewer, packet(owner));
            if (io.github.rpgclasses.content.race.AasimarForms.isActive(owner)) {
                io.github.rpgclasses.network.Net.toPlayer(viewer, new Form(owner.getUUID(), true));
            }
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    /** Cambios de raza o subraza (elección, comandos de administrador): se detectan cada segundo. */
    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        if ((p.tickCount + p.getId()) % 20 != 0) return;
        String[] r = raceOf(p);
        if (!(r[0] + "|" + r[1]).equals(SENT.get(p.getUUID()))) broadcast(p);
    }

    // ------------------------------------------------------------------ paquetes

    /** Servidor → cliente: raza, subraza y personalización de un jugador. */
    public record Sync(UUID player, String race, String subrace, CompoundTag look) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(player);
            buf.writeUtf(race, 64);
            buf.writeUtf(subrace, 64);
            buf.writeNbt(look);
        }

        public static Sync decode(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            String race = buf.readUtf(64);
            String sub = buf.readUtf(64);
            CompoundTag look = buf.readNbt();
            return new Sync(id, race, sub, look == null ? new CompoundTag() : look);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    io.github.rpgclasses.client.racelook.RaceLookClient.receive(player, race, subrace, RaceLook.load(look)));
        }
    }

    /** Cliente → servidor: la personalización nueva de su raza actual (validada y acotada aquí). */
    public record Update(CompoundTag look) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeNbt(look);
        }

        public static Update decode(FriendlyByteBuf buf) {
            CompoundTag t = buf.readNbt();
            return new Update(t == null ? new CompoundTag() : t);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            String[] r = raceOf(sender);
            if (r[0].isEmpty()) return;
            put(sender, r[0], RaceLook.load(look));
            broadcast(sender);
        }
    }

    /** Servidor → cliente: un jugador empieza o termina la Transformación Celestial. */
    public record Form(UUID player, boolean active) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(player);
            buf.writeBoolean(active);
        }

        public static Form decode(FriendlyByteBuf buf) {
            return new Form(buf.readUUID(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    io.github.rpgclasses.client.racelook.RaceLookClient.setTransformed(player, active));
        }
    }
}
