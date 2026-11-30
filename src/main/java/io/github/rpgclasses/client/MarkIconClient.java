package io.github.rpgclasses.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.network.Packets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import org.joml.Matrix4f;

/**
 * Marca de objetivo: un icono (el retrato de la subclase Francotirador) flota sobre la cabeza de la entidad marcada,
 * solo visible para quien la marcó. La usan la Marca de Mira del Francotirador y el Ojo Muerto del Pistolero
 * (Ingeniero); cualquier otra habilidad puede reutilizarla mandando {@link Packets.MarkIcon}.
 */
public final class MarkIconClient {
    private static final ResourceLocation ICON = RpgClasses.id("textures/gui/portrait/subclass/sniper.png");
    private static final Map<Integer, Long> MARKED = new HashMap<>();

    private MarkIconClient() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(MarkIconClient::onRenderLiving);
    }

    public static void onMark(Packets.MarkIcon msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        MARKED.entrySet().removeIf(e -> e.getValue() < now);
        long until = now + msg.ticks();
        for (int id : msg.ids()) {
            if (msg.ticks() <= 0) MARKED.remove(id);
            else MARKED.put(id, until);
        }
    }

    public static void clear() {
        MARKED.clear();
    }

    private static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
        if (MARKED.isEmpty()) return;
        LivingEntity entity = event.getEntity();
        Long until = MARKED.get(entity.getId());
        if (until == null || entity.level().getGameTime() > until) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == entity && mc.options.getCameraType().isFirstPerson()) return; // no sobre tu propia cabeza en 1ª persona
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(0, entity.getBbHeight() + 0.55, 0);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        float half = 0.22f;
        Matrix4f pose = ps.last().pose();
        VertexConsumer vc = event.getMultiBufferSource().getBuffer(RenderType.text(ICON));
        int light = 0xF000F0; // visible aunque sea de noche
        // Como las etiquetas de nombre: a doble cara (dos pasadas con el devanado invertido).
        vertex(vc, pose, half, -half, 0, 1, light);
        vertex(vc, pose, -half, -half, 1, 1, light);
        vertex(vc, pose, -half, half, 1, 0, light);
        vertex(vc, pose, half, half, 0, 0, light);
        vertex(vc, pose, half, half, 0, 0, light);
        vertex(vc, pose, -half, half, 1, 0, light);
        vertex(vc, pose, -half, -half, 1, 1, light);
        vertex(vc, pose, half, -half, 0, 1, light);
        ps.popPose();
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, float x, float y, float u, float v, int light) {
        vc.vertex(pose, x, y, 0).color(255, 255, 255, 255).uv(u, v).uv2(light).endVertex();
    }
}
