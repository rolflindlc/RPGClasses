package io.github.rpgclasses.network;

import io.github.rpgclasses.client.ClientHandlers;
import io.github.rpgclasses.content.RangerAbilities;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.ProgressionService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Todos los paquetes del mod. Los de servidor a cliente delegan en ClientHandlers a través de
 * DistExecutor, de modo que el servidor dedicado nunca carga clases de cliente.
 */
public final class Packets {
    private static final int MAX_JSON = 1 << 18;
    private static final int MAX_ID = 256;

    /** Servidor -> cliente: JSON en bruto de clases y subclases (el cliente lo interpreta igual que el servidor). */
    public record SyncDefinitions(Map<String, String> classes, Map<String, String> subclasses, Map<String, String> abilities,
                                  Map<String, String> races) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeMap(classes, (b, k) -> b.writeUtf(k, MAX_ID), (b, v) -> b.writeUtf(v, MAX_JSON));
            buf.writeMap(subclasses, (b, k) -> b.writeUtf(k, MAX_ID), (b, v) -> b.writeUtf(v, MAX_JSON));
            buf.writeMap(abilities, (b, k) -> b.writeUtf(k, MAX_ID), (b, v) -> b.writeUtf(v, MAX_JSON));
            buf.writeMap(races, (b, k) -> b.writeUtf(k, MAX_ID), (b, v) -> b.writeUtf(v, MAX_JSON));
        }

        public static SyncDefinitions decode(FriendlyByteBuf buf) {
            return new SyncDefinitions(
                    buf.readMap(b -> b.readUtf(MAX_ID), b -> b.readUtf(MAX_JSON)),
                    buf.readMap(b -> b.readUtf(MAX_ID), b -> b.readUtf(MAX_JSON)),
                    buf.readMap(b -> b.readUtf(MAX_ID), b -> b.readUtf(MAX_JSON)),
                    buf.readMap(b -> b.readUtf(MAX_ID), b -> b.readUtf(MAX_JSON)));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onDefinitions(this));
        }
    }

    /** Servidor -> cliente: progreso completo del propio jugador. */
    public record SyncPlayerData(CompoundTag data) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeNbt(data);
        }

        public static SyncPlayerData decode(FriendlyByteBuf buf) {
            CompoundTag tag = buf.readNbt();
            return new SyncPlayerData(tag == null ? new CompoundTag() : tag);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onPlayerData(this));
        }
    }

    /** Servidor -> cliente: el jugador no tiene clase; hay que mostrar la selección. */
    public record OpenClassSelection() {
        public void encode(FriendlyByteBuf buf) {}

        public static OpenClassSelection decode(FriendlyByteBuf buf) {
            return new OpenClassSelection();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientHandlers::onOpenSelection);
        }
    }

    /** Cliente -> servidor: una intención de progresión. El servidor la valida entera. */
    public record ClassAction(Action action, String arg) {
        public enum Action {
            CHOOSE_CLASS, SPEND_BRANCH, CHOOSE_SUBCLASS, SPEND_SUBCLASS, RESPEC_CLASS, RESPEC_SUBCLASS, CHOOSE_PERK, CHOOSE_RACE, CHOOSE_WALL,
            /** Comprar puntos de clase con XP: arg "1" o "max". */
            BUY_POINTS,
            /** Builds: arg = hueco (0..2). */
            SAVE_BUILD, LOAD_BUILD,
            /** Libro de Olvido en la mano: reinicio completo sin pérdida (tras confirmar). */
            USE_OBLIVION,
            /** Segunda clase (multiclase): arg "clase/rama"; gastar un punto; perk (arg = id del perk); reiniciarla. */
            CHOOSE_SECONDARY, SPEND_SECONDARY, CHOOSE_SECONDARY_PERK, RESPEC_SECONDARY
        }

        /** Argumento de CHOOSE_PERK: "rama/perk". */
        public static String perkArg(String branchId, String perkId) {
            return branchId + "/" + perkId;
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeEnum(action);
            buf.writeUtf(arg, MAX_ID);
        }

        public static ClassAction decode(FriendlyByteBuf buf) {
            return new ClassAction(buf.readEnum(Action.class), buf.readUtf(MAX_ID));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) ProgressionService.performAndReport(sender, action, arg);
        }
    }

    /** Cliente -> servidor: plan del árbol de habilidades (varias acciones de progresión en orden, un solo aviso). */
    public record ClassPlan(java.util.List<ClassAction> steps) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(steps.size());
            for (ClassAction step : steps) step.encode(buf);
        }

        public static ClassPlan decode(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            if (n < 0 || n > io.github.rpgclasses.server.ProgressionService.MAX_PLAN) {
                throw new io.netty.handler.codec.DecoderException("plan demasiado largo: " + n);
            }
            java.util.List<ClassAction> steps = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) steps.add(ClassAction.decode(buf));
            return new ClassPlan(java.util.List.copyOf(steps));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) ProgressionService.performPlan(sender, steps);
        }
    }

    /** Cliente -> servidor: tecla de habilidad pulsada (ranura 0, 1, 2). */
    public record UseAbility(int slot) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(slot);
        }

        public static UseAbility decode(FriendlyByteBuf buf) {
            return new UseAbility(buf.readByte());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null && !io.github.rpgclasses.content.DeathGamble.flipping(sender)
                    && !io.github.rpgclasses.content.Chronomancy.isFrozen(sender)
                    && !io.github.rpgclasses.content.race.SlimeForms.blocksActions(sender)
                    && !io.github.rpgclasses.cleric.Miracle.isDowned(sender)) AbilityService.use(sender, slot);
        }
    }

    /** Cliente -> servidor: tecla de habilidad racial (0 o 1; +2 si se pulsa agachado). */
    public record UseRaceAbility(int slot) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(slot);
        }

        public static UseRaceAbility decode(FriendlyByteBuf buf) {
            return new UseRaceAbility(buf.readByte());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null && !io.github.rpgclasses.content.DeathGamble.flipping(sender)
                    && !io.github.rpgclasses.content.Chronomancy.isFrozen(sender)
                    && !io.github.rpgclasses.cleric.Miracle.isDowned(sender)) {
                io.github.rpgclasses.content.race.RaceAbilities.use(sender, slot);
            }
        }
    }

    /** Cliente -> servidor: el jugador ha hecho un salto aéreo (ya ejecutado en su cliente). */
    /**
     * Cliente -> servidor: movimientos raciales que decide el cliente (adenda 0.7).
     * kind 0 = lanzamiento del Slime Resorte (value = ticks de carga); 1 = Viscoso se pega (entity = id o -1 si es
     * una pared); 2 = Viscoso se suelta.
     */
    public record RaceMotion(int kind, int value, int entity) {
        public static final int SPRING = 0, STICK = 1, UNSTICK = 2;

        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(kind);
            buf.writeVarInt(value);
            buf.writeVarInt(entity);
        }

        public static RaceMotion decode(FriendlyByteBuf buf) {
            return new RaceMotion(buf.readByte(), buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) io.github.rpgclasses.content.race.SlimeTraits.onMotion(sender, kind, value, entity);
        }
    }

    /** Servidor -> clientes cercanos: esfera de la Parada Temporal (id, centro, radio y duración; ticks 0 = se acaba ya). */
    public record TimeSphere(int id, double x, double y, double z, float radius, int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeFloat(radius);
            buf.writeVarInt(ticks);
        }

        public static TimeSphere decode(FriendlyByteBuf buf) {
            return new TimeSphere(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.ChronoFx.onSphere(this));
        }
    }

    /** Servidor -> jugador paralizado por una Parada Temporal: ticks que le quedan (0 = se acaba ya). */
    public record TimeFrozen(int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(ticks);
        }

        public static TimeFrozen decode(FriendlyByteBuf buf) {
            return new TimeFrozen(buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.ChronoFx.onFrozen(ticks));
        }
    }

    /** Servidor -> cliente: temblor de pantalla (pisotón del Coloso Titán); strength 0–1. */
    public record Shake(float strength) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeFloat(strength);
        }

        public static Shake decode(FriendlyByteBuf buf) {
            return new Shake(buf.readFloat());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.ShakeFx.add(strength));
        }
    }

    /** Servidor -> cliente: bloques del cinturón del Porteador que se dibujan sobre su cuerpo (6 como mucho). */
    public record BeltVisual(int entityId, java.util.List<net.minecraft.world.item.ItemStack> blocks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeVarInt(Math.min(6, blocks.size()));
            for (int i = 0; i < Math.min(6, blocks.size()); i++) buf.writeItem(blocks.get(i));
        }

        public static BeltVisual decode(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            int n = Math.min(6, buf.readVarInt());
            java.util.List<net.minecraft.world.item.ItemStack> list = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) list.add(buf.readItem());
            return new BeltVisual(id, list);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.BeltLayer.receive(entityId, blocks));
        }
    }

    /** Cliente -> servidor: Ctrl + Mayús + clic derecho con un bloque en la mano: guardarlo en el cinturón del Porteador. */
    public record BeltInsert() {
        public void encode(FriendlyByteBuf buf) {}

        public static BeltInsert decode(FriendlyByteBuf buf) {
            return new BeltInsert();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) io.github.rpgclasses.content.race.PorterBelt.insertHeld(sender);
        }
    }

    public record AirJump() {
        public void encode(FriendlyByteBuf buf) {}

        public static AirJump decode(FriendlyByteBuf buf) {
            return new AirJump();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) RangerAbilities.onAirJump(sender);
        }
    }

    private Packets() {}

    /** Servidor -> cliente: velocidad real de una flecha rápida (el paquete vanilla la recorta a 3,9 por eje). */
    public record ArrowVelocity(int entityId, double x, double y, double z) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
        }

        public static ArrowVelocity decode(FriendlyByteBuf buf) {
            return new ArrowVelocity(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onArrowVelocity(this));
        }
    }

    /** Servidor -> cliente: aliados del jugador y quién le tiene como aliado. */
    public record SyncAllies(java.util.List<Entry> allies, java.util.List<Entry> alliedBy) {
        public record Entry(java.util.UUID id, String name) {}

        private static void write(FriendlyByteBuf buf, java.util.List<Entry> list) {
            buf.writeVarInt(list.size());
            for (Entry e : list) {
                buf.writeUUID(e.id());
                buf.writeUtf(e.name(), 64);
            }
        }

        private static java.util.List<Entry> read(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            java.util.List<Entry> out = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) out.add(new Entry(buf.readUUID(), buf.readUtf(64)));
            return out;
        }

        public void encode(FriendlyByteBuf buf) {
            write(buf, allies);
            write(buf, alliedBy);
        }

        public static SyncAllies decode(FriendlyByteBuf buf) {
            return new SyncAllies(read(buf), read(buf));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onSyncAllies(this));
        }
    }

    /** Cliente -> servidor: marcar o desmarcar a un jugador como aliado (pantalla de aliados). */
    public record SetAlly(java.util.UUID target, boolean ally) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(target);
            buf.writeBoolean(ally);
        }

        public static SetAlly decode(FriendlyByteBuf buf) {
            return new SetAlly(buf.readUUID(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            io.github.rpgclasses.server.Allies.set(player, target,
                    io.github.rpgclasses.server.Allies.nameOf(player.server, target), ally);
        }
    }

    /** Servidor -> clientes que ven al jugador: Apuesta con la Muerte, moneda en el aire con el resultado ya decidido. */
    public record CoinFlip(int entityId, boolean win, int flipTicks, int showTicks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeBoolean(win);
            buf.writeVarInt(flipTicks);
            buf.writeVarInt(showTicks);
        }

        public static CoinFlip decode(FriendlyByteBuf buf) {
            return new CoinFlip(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.CoinFlipFx.start(this));
        }
    }

    /** Cargas de postura de un Monje (para él: barra sobre la vida; para todos: efecto en los puños). */
    public record MonkChargesSync(int entityId, int stance, int charges, int max, int threshold, boolean armed) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeByte(stance);
            buf.writeVarInt(charges);
            buf.writeVarInt(max);
            buf.writeVarInt(threshold);
            buf.writeBoolean(armed);
        }

        public static MonkChargesSync decode(FriendlyByteBuf buf) {
            return new MonkChargesSync(buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.MonkChargeFx.receive(this));
        }
    }

    /** Una mascota en el Libro de Vínculos: vinculada (con estadísticas si está cargada) o cercana sin vincular. */
    public record BookEntry(java.util.UUID id, String name, String type, boolean loaded, float health, float maxHealth,
                            double attack, double speed, boolean boosted) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUtf(name, 64);
            buf.writeUtf(type, 128);
            buf.writeBoolean(loaded);
            buf.writeFloat(health);
            buf.writeFloat(maxHealth);
            buf.writeDouble(attack);
            buf.writeDouble(speed);
            buf.writeBoolean(boosted);
        }

        static BookEntry read(FriendlyByteBuf buf) {
            return new BookEntry(buf.readUUID(), buf.readUtf(64), buf.readUtf(128), buf.readBoolean(), buf.readFloat(),
                    buf.readFloat(), buf.readDouble(), buf.readDouble(), buf.readBoolean());
        }
    }

    /** Un punto de destino guardado en el Libro de Vínculos. */
    public record BookPoint(boolean set, String dim, int x, int y, int z) {}

    /** Servidor -> cliente: contenido del Libro de Vínculos (abre la pantalla al llegar). */
    public record BondBookSync(java.util.List<BookEntry> bonded, java.util.List<BookEntry> nearby,
                               java.util.List<BookPoint> points, int selected) {
        public void encode(FriendlyByteBuf buf) {
            writeEntries(buf, bonded);
            writeEntries(buf, nearby);
            buf.writeVarInt(points.size());
            for (BookPoint p : points) {
                buf.writeBoolean(p.set());
                buf.writeUtf(p.dim(), 128);
                buf.writeVarInt(p.x());
                buf.writeVarInt(p.y());
                buf.writeVarInt(p.z());
            }
            buf.writeVarInt(selected);
        }

        private static void writeEntries(FriendlyByteBuf buf, java.util.List<BookEntry> list) {
            buf.writeVarInt(list.size());
            for (BookEntry e : list) e.write(buf);
        }

        private static java.util.List<BookEntry> readEntries(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 64);
            java.util.List<BookEntry> out = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) out.add(BookEntry.read(buf));
            return out;
        }

        public static BondBookSync decode(FriendlyByteBuf buf) {
            java.util.List<BookEntry> bonded = readEntries(buf);
            java.util.List<BookEntry> nearby = readEntries(buf);
            int n = Math.min(buf.readVarInt(), 8);
            java.util.List<BookPoint> points = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                points.add(new BookPoint(buf.readBoolean(), buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
            }
            return new BondBookSync(bonded, nearby, points, buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onBondBookSync(this));
        }
    }

    /** Cliente -> servidor: acción del Libro de Vínculos (vincular, romper, guardar punto, elegir destino). */
    public record BondBookAction(int kind, java.util.UUID pet, int slot) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(kind);
            buf.writeUUID(pet);
            buf.writeVarInt(slot);
        }

        public static BondBookAction decode(FriendlyByteBuf buf) {
            return new BondBookAction(buf.readVarInt(), buf.readUUID(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) io.github.rpgclasses.content.BondBook.act(player, kind, pet, slot);
        }
    }

    // ------------------------------------------------------------------ Bardo

    /** Cliente -> servidor: resultado de una nota del minijuego (tipo de BardState y carril). */
    public record BardNote(int type, int lane) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(type);
            buf.writeByte(lane);
        }

        public static BardNote decode(FriendlyByteBuf buf) {
            return new BardNote(buf.readByte(), buf.readByte());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || type < 0 || type > 4 || lane < 0 || lane > 3) return;
            io.github.rpgclasses.bard.BardState.onNote(player, type, lane);
        }
    }

    /** Servidor -> cliente: combo, etapa de Armonía y ticks de Crescendo del Bardo. {@code bard} = false: deja de serlo. */
    public record BardSync(int combo, int stage, int crescendoTicks, boolean bard) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(combo);
            buf.writeVarInt(stage);
            buf.writeVarInt(crescendoTicks);
            buf.writeBoolean(bard);
        }

        public static BardSync decode(FriendlyByteBuf buf) {
            return new BardSync(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.bard.RhythmGame.onSync(this));
        }
    }

    /** Servidor -> clientes: una criatura baila (Baile Forzado) durante esos ticks. */
    public record DanceSync(int entityId, int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeVarInt(ticks);
        }

        public static DanceSync decode(FriendlyByteBuf buf) {
            return new DanceSync(buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.bard.DanceFx.onSync(this));
        }
    }

    // ------------------------------------------------------------------ Clérigo (protocolo 18)

    /** Servidor -> clientes: un jugador queda tumbado por el Milagro durante esos ticks (0 = se levanta o muere). */
    public record ClericDowned(int entityId, int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeVarInt(ticks);
        }

        public static ClericDowned decode(FriendlyByteBuf buf) {
            return new ClericDowned(buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.cleric.ClericClient.onDowned(this));
        }
    }

    /** Servidor -> clientes: esfera de Santuario {@code id} anclada a una entidad; {@code ticks} restantes (0 = termina); {@code shield}: vida que le queda (0-1). */
    public record SanctuarySync(int id, int anchorId, float radius, int expandTicks, int ticks, float shield) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(anchorId);
            buf.writeFloat(radius);
            buf.writeVarInt(expandTicks);
            buf.writeVarInt(ticks);
            buf.writeFloat(shield);
        }

        public static SanctuarySync decode(FriendlyByteBuf buf) {
            return new SanctuarySync(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readFloat());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.cleric.ClericClient.onSanctuary(this));
        }
    }

    /**
     * Servidor -> clientes que ven al Clérigo (y él mismo): el jugador {@code entityId} reza por el aliado
     * {@code targetId} como una cabeza de {@code size} bloques que no se aleja más de {@code range} bloques, o deja de
     * rezar ({@code targetId} = -1).
     */
    public record PrayerState(int entityId, int targetId, float range, float size) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
            buf.writeVarInt(targetId + 1);
            buf.writeFloat(range);
            buf.writeFloat(size);
        }

        public static PrayerState decode(FriendlyByteBuf buf) {
            return new PrayerState(buf.readVarInt(), buf.readVarInt() - 1, buf.readFloat(), buf.readFloat());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.cleric.ClericClient.onPrayerState(this));
        }
    }

    /** Servidor -> cliente: aliados por los que puede rezar y por quién reza ahora (o null). Abre la lista. */
    public record PrayerList(java.util.List<Entry> entries, java.util.UUID current) {
        public record Entry(java.util.UUID id, String name, int distance) {}

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(Math.min(entries.size(), 64));
            for (int i = 0; i < Math.min(entries.size(), 64); i++) {
                Entry e = entries.get(i);
                buf.writeUUID(e.id());
                buf.writeUtf(e.name(), 64);
                buf.writeVarInt(e.distance());
            }
            buf.writeBoolean(current != null);
            if (current != null) buf.writeUUID(current);
        }

        public static PrayerList decode(FriendlyByteBuf buf) {
            int n = Math.min(64, buf.readVarInt());
            java.util.List<Entry> list = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) list.add(new Entry(buf.readUUID(), buf.readUtf(64), buf.readVarInt()));
            java.util.UUID current = buf.readBoolean() ? buf.readUUID() : null;
            return new PrayerList(list, current);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.cleric.ClericClient.onPrayerList(this));
        }
    }

    /** Cliente -> servidor: rezar por ese aliado (o null = dejar de rezar). */
    public record PrayerSelect(java.util.UUID ally) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeBoolean(ally != null);
            if (ally != null) buf.writeUUID(ally);
        }

        public static PrayerSelect decode(FriendlyByteBuf buf) {
            return new PrayerSelect(buf.readBoolean() ? buf.readUUID() : null);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) io.github.rpgclasses.cleric.Prayer.select(sender, ally);
        }
    }

    /** Cliente -> servidor: se suelta la tecla de habilidad de la ranura {@code slot} (Santuario). */
    public record AbilityRelease(int slot) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(slot);
        }

        public static AbilityRelease decode(FriendlyByteBuf buf) {
            return new AbilityRelease(buf.readByte());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) io.github.rpgclasses.cleric.Sanctuary.release(sender);
        }
    }

    // ------------------------------------------------------------------ Maestro del Giro (protocolo 22)

    /** Cliente -> servidor: clic con la bandolera en la mano (0 izquierdo, 1 soltar el derecho, 2 pulsar el derecho), agachado o no. */
    public record SphereThrow(int kind, boolean sneak) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(kind);
            buf.writeBoolean(sneak);
        }

        public static SphereThrow decode(FriendlyByteBuf buf) {
            return new SphereThrow(buf.readByte(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null && !io.github.rpgclasses.content.DeathGamble.flipping(sender)
                    && !io.github.rpgclasses.content.Chronomancy.isFrozen(sender)
                    && !io.github.rpgclasses.content.race.SlimeForms.blocksActions(sender)
                    && !io.github.rpgclasses.cleric.Miracle.isDowned(sender)) {
                io.github.rpgclasses.server.DebugLog.guard(sender, "lanzar bola",
                        () -> io.github.rpgclasses.spin.SpinThrow.onThrowPacket(sender, kind, sneak));
            }
        }
    }

    /** Cliente -> servidor: tecla de cambiar de bola. */
    public record SphereCycle() {
        public void encode(FriendlyByteBuf buf) {}

        public static SphereCycle decode(FriendlyByteBuf buf) {
            return new SphereCycle();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) io.github.rpgclasses.spin.SpinThrow.onCycle(sender);
        }
    }

    /** Servidor -> cliente: barra de Giro (0-1) y si es Maestro del Giro. */
    public record SpinSync(float spin, boolean active) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeFloat(spin);
            buf.writeBoolean(active);
        }

        public static SpinSync decode(FriendlyByteBuf buf) {
            return new SpinSync(buf.readFloat(), buf.readBoolean());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.spin.SpinClient.onSync(this));
        }
    }

    /** Servidor -> cliente: efecto visual del Maestro del Giro (ver spin.SpinFxSender: temblor, onomatopeya, cinemática...). */
    public record SpinFx(int kind, double x, double y, double z, float value) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByte(kind);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeFloat(value);
        }

        public static SpinFx decode(FriendlyByteBuf buf) {
            return new SpinFx(buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.spin.SpinClient.onFx(this));
        }
    }

    /**
     * Servidor -> cliente (solo al que la lanza): la cinemática del Rectángulo Dorado va por el tic {@code tick} de su guion
     * (spin.GoldenRectangle), con este objetivo y esta bola (-1 si aún no hay). {@code tick} &lt; 0: termina.
     */
    public record SpinCinematic(int targetId, int sphereId, int tick) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(targetId);
            buf.writeVarInt(sphereId);
            buf.writeVarInt(tick);
        }

        public static SpinCinematic decode(FriendlyByteBuf buf) {
            return new SpinCinematic(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.spin.SpinCinematic.onPacket(this));
        }
    }

    /**
     * Servidor -> cliente: estas entidades llevan la marca de objetivo (icono del retrato del Francotirador) durante
     * {@code ticks}; {@code ticks} ≤ 0 la quita al momento. La usan la Marca de Mira (Francotirador) y el Ojo Muerto
     * (Pistolero del Ingeniero).
     */
    public record MarkIcon(int[] ids, int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarIntArray(ids);
            buf.writeVarInt(ticks);
        }

        public static MarkIcon decode(FriendlyByteBuf buf) {
            return new MarkIcon(buf.readVarIntArray(512), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.MarkIconClient.onMark(this));
        }
    }

    /**
     * Escondite del Francotirador (revisión de balance del 07-12-2026): no dibujar el nombre del jugador {@code id}
     * durante {@code ticks} (0: volver a dibujarlo). El servidor lo refresca cada segundo mientras dura.
     */
    public record HiddenName(int id, int ticks) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(ticks);
        }

        public static HiddenName decode(FriendlyByteBuf buf) {
            return new HiddenName(buf.readVarInt(), buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> io.github.rpgclasses.client.HiddenNameClient.onPacket(this));
        }
    }
}
