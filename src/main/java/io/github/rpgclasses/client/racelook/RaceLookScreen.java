package io.github.rpgclasses.client.racelook;

import io.github.rpgclasses.client.UiStyle;
import io.github.rpgclasses.client.racelook.LookParts.SlotDef;
import io.github.rpgclasses.client.racelook.LookParts.Variant;
import io.github.rpgclasses.content.race.look.RaceLook;
import io.github.rpgclasses.content.race.look.RaceLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Pantalla de aspecto racial: para cada ranura de su raza (orejas, cuernos...) el jugador elige la forma (cualquiera
 * de su raza), el color (el de la subraza, el de su piel o pelo, o uno libre) y ajusta un poco la posición, el giro y
 * el tamaño. A la izquierda se ve a sí mismo con los cambios (arrastrar para girarlo). También oculta sus rasgos a
 * todos y decide si ve los de los demás. Se abre con el botón Aspecto de la pestaña Raza.
 */
public class RaceLookScreen extends Screen {
    private static final int ROW = 22;
    private final Screen parent;
    private final RaceLook working;
    private final RaceLookRegistry.RaceEntry race;
    private final String subrace;
    private int slotIndex;
    private float previewYaw = 25f;
    private boolean dragging;
    private int previewRight;
    /** Color mostrado en la muestra (RGB). */
    private int swatch;
    private float hue, sat, bri;

    public RaceLookScreen(Screen parent) {
        super(Component.translatable("ui.rites_and_paths.look.title"));
        this.parent = parent;
        LocalPlayer me = Minecraft.getInstance().player;
        RaceLookClient.Entry e = me == null ? null : RaceLookClient.entry(me);
        this.race = e == null ? null : RaceLookRegistry.race(e.race());
        this.subrace = e == null ? "" : e.subrace();
        this.working = RaceLookClient.ownLook();
        RaceLookClient.setPreview(working);
    }

    /** Si el jugador local tiene una raza con rasgos (para enseñar el botón). */
    public static boolean available() {
        LocalPlayer me = Minecraft.getInstance().player;
        RaceLookClient.Entry e = me == null ? null : RaceLookClient.entry(me);
        return e != null && RaceLookRegistry.race(e.race()) != null;
    }

    private SlotDef slot() {
        return race.slots.get(Mth.clamp(slotIndex, 0, race.slots.size() - 1));
    }

    private RaceLook.Slot adj() {
        return working.edit(slot().id());
    }

    @Override
    protected void init() {
        previewRight = Math.max(120, width / 3);
        int footerY = height - 26;
        int cx = width / 2;
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.look.save"), b -> save())
                .bounds(cx - 104, footerY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.look.cancel"), b -> onClose())
                .bounds(cx + 4, footerY, 100, 20).build());
        if (race == null || race.slots.isEmpty()) return;

        int x0 = previewRight + 10;
        int w = Math.min(320, width - x0 - 10);
        int half = (w - 4) / 2;
        int x1 = x0 + half + 4;
        int y = 30;
        SlotDef slot = slot();
        RaceLook.Slot adj = adj();
        LocalPlayer me = Minecraft.getInstance().player;
        swatch = me == null ? 0xFFFFFF : RaceLookClient.color(me, race, slot, subrace, adj);
        float[] hsv = rgbToHsv(swatch);
        hue = hsv[0]; sat = hsv[1]; bri = hsv[2];

        // Ranura y forma.
        arrows(x0, y, w, Component.translatable("racelook.rites_and_paths.slot." + slot.id()), d -> {
            slotIndex = Math.floorMod(slotIndex + d, race.slots.size());
            rebuildWidgets();
        });
        y += ROW;
        Variant current = RaceLookClient.variant(race, slot, subrace, adj);
        arrows(x0, y, w, variantName(slot, current), d -> {
            List<Variant> vs = slot.variants();
            int i = Math.max(0, vs.indexOf(RaceLookClient.variant(race, slot, subrace, adj())));
            adj().variant = vs.get(Math.floorMod(i + d, vs.size())).id();
            rebuildWidgets();
        });
        y += ROW;
        // Color.
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.look.color." + adj.colorMode.name().toLowerCase(Locale.ROOT)),
                b -> {
                    RaceLook.ColorMode[] modes = RaceLook.ColorMode.values();
                    RaceLook.ColorMode next = modes[(adj().colorMode.ordinal() + 1) % modes.length];
                    adj().colorMode = next;
                    if (next == RaceLook.ColorMode.CUSTOM) adj().color = swatch;
                    rebuildWidgets();
                }).bounds(x0, y, half, 20).build());
        swatchX = x1;
        swatchY = y;
        swatchW = half;
        y += ROW;
        addRenderableWidget(new Slider(x0, y, half, 0, 360, hue * 360,
                v -> Component.translatable("ui.rites_and_paths.look.hue", (int) Math.round(v)), v -> { hue = (float) v / 360f; customColor(); }));
        addRenderableWidget(new Slider(x1, y, half, 0, 100, sat * 100,
                v -> Component.translatable("ui.rites_and_paths.look.saturation", (int) Math.round(v)), v -> { sat = (float) v / 100f; customColor(); }));
        y += ROW;
        addRenderableWidget(new Slider(x0, y, half, 0, 100, bri * 100,
                v -> Component.translatable("ui.rites_and_paths.look.brightness", (int) Math.round(v)), v -> { bri = (float) v / 100f; customColor(); }));
        addRenderableWidget(new Slider(x1, y, half, RaceLook.MIN_SCALE * 100, RaceLook.MAX_SCALE * 100, adj.scale * 100,
                v -> Component.translatable("ui.rites_and_paths.look.scale", (int) Math.round(v)), v -> adj().scale = Math.round(v) / 100f));
        y += ROW;
        float off = RaceLook.MAX_OFFSET;
        addRenderableWidget(new Slider(x0, y, half, -off, off, adj.x,
                v -> Component.translatable("ui.rites_and_paths.look.x", px(v)), v -> adj().x = snap(v)));
        addRenderableWidget(new Slider(x1, y, half, -off, off, adj.y,
                v -> Component.translatable("ui.rites_and_paths.look.y", px(v)), v -> adj().y = snap(v)));
        y += ROW;
        float ang = RaceLook.MAX_ANGLE;
        addRenderableWidget(new Slider(x0, y, half, -off, off, adj.z,
                v -> Component.translatable("ui.rites_and_paths.look.z", px(v)), v -> adj().z = snap(v)));
        addRenderableWidget(new Slider(x1, y, half, -ang, ang, adj.pitch,
                v -> Component.translatable("ui.rites_and_paths.look.pitch", (int) Math.round(v)), v -> adj().pitch = Math.round(v)));
        y += ROW;
        addRenderableWidget(new Slider(x0, y, half, -ang, ang, adj.splay,
                v -> Component.translatable("ui.rites_and_paths.look.splay", (int) Math.round(v)), v -> adj().splay = Math.round(v)));
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.look.reset"), b -> {
            working.slots.remove(slot().id());
            rebuildWidgets();
        }).bounds(x1, y, half, 20).build());
        y += ROW + 4;
        addRenderableWidget(Button.builder(Component.translatable(working.hidden ? "ui.rites_and_paths.look.own_off" : "ui.rites_and_paths.look.own_on"),
                b -> {
                    working.hidden = !working.hidden;
                    rebuildWidgets();
                }).bounds(x0, y, half, 20).build());
        boolean others = io.github.rpgclasses.config.ClientConfig.raceTraitsOthers();
        addRenderableWidget(Button.builder(Component.translatable(others ? "ui.rites_and_paths.look.others_on" : "ui.rites_and_paths.look.others_off"),
                b -> {
                    io.github.rpgclasses.config.ClientConfig.setRaceTraitsOthers(!io.github.rpgclasses.config.ClientConfig.raceTraitsOthers());
                    rebuildWidgets();
                }).bounds(x1, y, half, 20).build());
    }

    private int swatchX, swatchY, swatchW;

    private void customColor() {
        RaceLook.Slot a = adj();
        a.colorMode = RaceLook.ColorMode.CUSTOM;
        swatch = Mth.hsvToRgb(Mth.clamp(hue, 0f, 0.999f), sat, bri) & 0xFFFFFF;
        a.color = swatch;
    }

    private static float snap(double v) {
        return Math.round(v * 4) / 4f;
    }

    private static String px(double v) {
        float s = snap(v);
        return (s > 0 ? "+" : "") + (s == (int) s ? String.valueOf((int) s) : String.valueOf(s));
    }

    private static Component variantName(SlotDef slot, Variant v) {
        if (v == null || RaceLookRegistry.NONE.equals(v.id())) return Component.translatable("racelook.rites_and_paths.variant.none");
        return Component.translatable("racelook.rites_and_paths.variant." + slot.id() + "." + v.id());
    }

    /** Fila "‹ texto ›": botones de flecha a los lados. */
    private void arrows(int x, int y, int w, Component label, java.util.function.IntConsumer step) {
        addRenderableWidget(Button.builder(Component.literal("<"), b -> step.accept(-1)).bounds(x, y, 20, 20).build());
        Button mid = Button.builder(label, b -> step.accept(1)).bounds(x + 22, y, w - 44, 20).build();
        addRenderableWidget(mid);
        addRenderableWidget(Button.builder(Component.literal(">"), b -> step.accept(1)).bounds(x + w - 20, y, 20, 20).build());
    }

    private void save() {
        io.github.rpgclasses.network.Net.CHANNEL.sendToServer(new RaceLooks.Update(working.save()));
        onClose();
    }

    @Override
    public void onClose() {
        RaceLookClient.setPreview(null);
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        // Si otra pantalla la sustituye sin pasar por onClose (o se desconecta), no queda la vista previa puesta.
        if (minecraft == null || minecraft.screen != this) RaceLookClient.setPreview(null);
        super.removed();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        UiStyle.panel(g, 6, 6, previewRight, height - 32);
        g.drawCenteredString(font, title, width / 2, 10, UiStyle.GOLD);
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null) {
            float s = io.github.rpgclasses.content.race.RaceTraits.scale(me);
            int size = (int) (Math.min(previewRight - 20, height - 80) * 0.38f / Math.max(0.5f, s));
            renderPreview(g, (6 + previewRight) / 2, height - 52, size, me);
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.look.drag"), (6 + previewRight) / 2, height - 46, 0xFFAAAAAA);
        }
        if (race == null || race.slots.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.look.no_traits"), (previewRight + width) / 2, height / 2, 0xFFFFFFFF);
        } else {
            g.fill(swatchX, swatchY, swatchX + swatchW, swatchY + 20, 0xFF000000);
            g.fill(swatchX + 1, swatchY + 1, swatchX + swatchW - 1, swatchY + 19, 0xFF000000 | swatch);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** El jugador girado según {@link #previewYaw} (como el inventario, pero girable para ver la cola o la espalda). */
    private void renderPreview(GuiGraphics g, int x, int y, int scale, LocalPlayer p) {
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX((float) Math.toRadians(-8));
        pose.mul(cam);
        float bodyRot = p.yBodyRot, yRot = p.getYRot(), xRot = p.getXRot(), headO = p.yHeadRotO, head = p.yHeadRot;
        p.yBodyRot = 180f + previewYaw;
        p.setYRot(180f + previewYaw);
        p.setXRot(0f);
        p.yHeadRot = p.getYRot();
        p.yHeadRotO = p.getYRot();
        InventoryScreen.renderEntityInInventory(g, x, y, scale, pose, cam, p);
        p.yBodyRot = bodyRot;
        p.setYRot(yRot);
        p.setXRot(xRot);
        p.yHeadRotO = headO;
        p.yHeadRot = head;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (mx < previewRight && my < height - 32 && button == 0) {
            dragging = true;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            previewYaw = (float) ((previewYaw - dx * 1.5) % 360);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static float[] rgbToHsv(int rgb) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        float h = 0f;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    /** Deslizador con valor real entre min y max. */
    private static final class Slider extends AbstractSliderButton {
        private final double min, max;
        private final DoubleFunction<Component> label;
        private final DoubleConsumer set;

        Slider(int x, int y, int w, double min, double max, double current, DoubleFunction<Component> label, DoubleConsumer set) {
            super(x, y, w, 20, Component.empty(), Mth.clamp((current - min) / (max - min), 0, 1));
            this.min = min;
            this.max = max;
            this.label = label;
            this.set = set;
            updateMessage();
        }

        private double real() {
            return min + value * (max - min);
        }

        @Override
        protected void updateMessage() {
            if (label != null) setMessage(label.apply(real()));
        }

        @Override
        protected void applyValue() {
            set.accept(real());
        }
    }
}
