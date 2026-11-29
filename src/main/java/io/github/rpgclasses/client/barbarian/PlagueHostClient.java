package io.github.rpgclasses.client.barbarian;

import io.github.rpgclasses.client.hud.HudLayout;
import io.github.rpgclasses.content.barbarian.PlagueHost;
import io.github.rpgclasses.content.ranger.RopeArrow;
import io.github.rpgclasses.registry.ReworkRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SilverfishRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Cliente de las subclases rehechas con objetos propios: la barra de Saciedad del Huésped de la Plaga (y el brillo del
 * huésped para su dueño), la flecha de cuerda y las larvas.
 */
public final class PlagueHostClient {
    private static PlagueHost.Sync sync;

    private PlagueHostClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(ReworkRegistry.ROPE_ARROW_ENTITY.get(), RopeArrowRenderer::new);
            e.registerEntityRenderer(ReworkRegistry.LARVA.get(), SilverfishRenderer::new);
        });
        modBus.addListener((RegisterGuiOverlaysEvent e) ->
                e.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "plague_host", HudLayout.wrap("plague_host", PlagueHostClient::render)));
    }

    public static void onSync(PlagueHost.Sync msg) {
        sync = msg.host() ? msg : null;
    }

    /** El huésped brilla para el dueño del parásito (HealerGlowMixin). */
    public static boolean glows(Entity e) {
        return sync != null && sync.out() && e.getId() == sync.hostId();
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (sync == null || mc.player == null || mc.options.hideGui) return;
        int w = 60, x = width / 2 - 91 - 6 - w, y = height - 30;
        g.fill(x - 1, y - 1, x + w + 1, y + 5, 0xC0000000);
        int color = sync.satiety() > 0.6f ? 0xFF6FBF3A : sync.satiety() < 0.2f ? 0xFFB03030 : 0xFF9C8A3A;
        if (sync.out()) color = 0xFF5A5A5A;
        g.fill(x, y, x + Math.round(w * Math.max(0, Math.min(1, sync.satiety()))), y + 4, color);
        Component label = sync.out()
                ? Component.translatable("hud.rites_and_paths.parasite_out", sync.seconds())
                : Component.translatable("hud.rites_and_paths.parasite", Math.round(sync.satiety() * 100));
        g.drawString(mc.font, label, x, y - 10, 0xFFE6E6E6);
        HudLayout.report("plague_host", x - 1, y - 10, w + 2, 16);
    }

    /** Flecha de cuerda: la textura de la flecha normal. */
    static final class RopeArrowRenderer extends ArrowRenderer<RopeArrow> {
        private static final ResourceLocation TEXTURE = new ResourceLocation("textures/entity/projectiles/arrow.png");

        RopeArrowRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public ResourceLocation getTextureLocation(RopeArrow arrow) {
            return TEXTURE;
        }
    }
}
