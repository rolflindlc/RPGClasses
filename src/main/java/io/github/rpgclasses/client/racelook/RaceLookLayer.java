package io.github.rpgclasses.client.racelook;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.rpgclasses.client.racelook.LookParts.Piece;
import io.github.rpgclasses.client.racelook.LookParts.Side;
import io.github.rpgclasses.content.race.look.RaceLook;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;

import java.util.List;

/**
 * Capa del jugador que dibuja los rasgos visuales de su raza pegados a las partes del modelo vanilla (siguen sus
 * animaciones). Con Epic Fight esta misma capa se sustituye por {@link RaceLookEpicFight}, que usa los huesos de su
 * esqueleto y la parte común {@link #drawBone}.
 */
public class RaceLookLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final ResourceLocation TEX = new ResourceLocation("rites_and_paths", "textures/entity/race_look/base.png");
    static final ResourceLocation SHELL_TEX = new ResourceLocation("rites_and_paths", "textures/entity/race_look/shell.png");
    private static final float SHELL_ALPHA = 0.55f;
    private static final Bone[] BODY_BONES = {Bone.HEAD, Bone.BODY_UPPER, Bone.BODY_LOWER, Bone.R_ARM, Bone.R_FOREARM,
            Bone.L_ARM, Bone.L_FOREARM, Bone.R_LEG, Bone.R_SHIN, Bone.L_LEG, Bone.L_SHIN};

    public RaceLookLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    public static Bone[] bodyBones() {
        return BODY_BONES;
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer p, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        List<RaceLookClient.Active> act = RaceLookClient.active(p);
        if (act.isEmpty()) return;
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        for (Bone bone : BODY_BONES) {
            ModelPart part = vanillaPart(model, bone);
            if (part == null || !part.visible || skipBone(p, bone)) continue;
            ps.pushPose();
            part.translateAndRotate(ps);
            drawBone(bone, act, p, ps, buf, light, partialTick);
            ps.popPose();
        }
    }

    /** La parte del modelo vanilla de cada hueso (los del antebrazo y la espinilla son el mismo brazo o pierna). */
    public static ModelPart vanillaPart(PlayerModel<?> m, Bone bone) {
        return switch (bone) {
            case HEAD -> m.head;
            case BODY_UPPER, BODY_LOWER -> m.body;
            case R_ARM, R_FOREARM -> m.rightArm;
            case L_ARM, L_FOREARM -> m.leftArm;
            case R_LEG, R_SHIN -> m.rightLeg;
            case L_LEG, L_SHIN -> m.leftLeg;
            case HORSE -> null;
        };
    }

    /** El Centauro no tiene piernas humanas. */
    static boolean skipBone(AbstractClientPlayer p, Bone bone) {
        boolean leg = bone == Bone.R_LEG || bone == Bone.R_SHIN || bone == Bone.L_LEG || bone == Bone.L_SHIN;
        return leg && io.github.rpgclasses.client.CentaurRender.drawsBody(p);
    }

    /** Lomo del caballo del Centauro: lo llama {@code CentaurRender} con la pose de su tronco. */
    public static void drawHorse(AbstractClientPlayer p, PoseStack ps, MultiBufferSource buf, int light, float partialTick, ModelPart body) {
        List<RaceLookClient.Active> act = RaceLookClient.active(p);
        if (act.isEmpty()) return;
        ps.pushPose();
        body.translateAndRotate(ps);
        drawBone(Bone.HORSE, act, p, ps, buf, light, partialTick);
        ps.popPose();
    }

    /** Dibuja las piezas de un hueso; la PoseStack ya está en el sistema de la parte vanilla (píxeles / 16). */
    static void drawBone(Bone bone, List<RaceLookClient.Active> act, AbstractClientPlayer p, PoseStack ps, MultiBufferSource buf,
                         int light, float pt) {
        boolean chestArmor = p.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem;
        boolean slim = "slim".equals(p.getModelName());
        int overlay = LivingEntityRenderer.getOverlayCoords(p, 0f);
        for (RaceLookClient.Active a : act) {
            Piece pc = a.piece();
            if (pc.underChest() && chestArmor) continue;
            boolean direct = pc.bone() == bone && pc.side() != Side.LEFT_ONLY;
            boolean mirrored = (pc.side() == Side.PAIR || pc.side() == Side.LEFT_ONLY) && pc.bone().mirror() == bone;
            if (direct) drawPiece(a, false, slim && bone.arm(), p, ps, buf, light, overlay, pt);
            if (mirrored) drawPiece(a, true, slim && bone.arm(), p, ps, buf, light, overlay, pt);
        }
    }

    private static void drawPiece(RaceLookClient.Active a, boolean mirror, boolean slimArm, AbstractClientPlayer p, PoseStack ps,
                                  MultiBufferSource buf, int light, int overlay, float pt) {
        Piece pc = a.piece();
        RaceLook.Slot adj = a.adjust();
        ps.pushPose();
        if (mirror) ps.scale(-1f, 1f, 1f);
        // Brazo fino (Alex): un píxel menos de ancho por fuera.
        if (slimArm) ps.translate((pc.role() == LookParts.Role.SHELL ? 0.5f : 1f) / 16f, 0f, 0f);
        float ax = pc.ax() / 16f, ay = pc.ay() / 16f, az = pc.az() / 16f;
        ps.translate(ax, ay, az);
        if (adj != null) {
            // x positivo = hacia fuera (el lado derecho del jugador es −x; el izquierdo va reflejado), y positivo = arriba.
            ps.translate(-adj.x / 16f, -adj.y / 16f, adj.z / 16f);
            if (adj.pitch != 0) ps.mulPose(Axis.XP.rotationDegrees(-adj.pitch));
            if (adj.splay != 0) ps.mulPose(Axis.ZP.rotationDegrees(-adj.splay));
            if (adj.scale != 1f) ps.scale(adj.scale, adj.scale, adj.scale);
        }
        switch (pc.anim()) {
            case TAIL_SWAY -> ps.mulPose(Axis.YP.rotation(RaceLookClient.sway(p, pt)));
            case BOB -> ps.translate(0f, Mth.sin((p.tickCount + pt) * 0.08f) * 0.03f, 0f);
            case FLAP -> ps.mulPose(Axis.YP.rotation(Mth.sin((p.tickCount + pt) * 0.25f) * 0.3f));
            default -> {}
        }
        ps.translate(-ax, -ay, -az);
        float r = (a.color() >> 16 & 255) / 255f, g = (a.color() >> 8 & 255) / 255f, b = (a.color() & 255) / 255f;
        switch (pc.role()) {
            case SOLID -> pc.part().render(ps, buf.getBuffer(RenderType.entityCutoutNoCull(TEX)), light, overlay, r, g, b, 1f);
            case GLOW -> pc.part().render(ps, buf.getBuffer(RenderType.entityTranslucentEmissive(TEX)), LightTexture.FULL_BRIGHT,
                    overlay, r, g, b, 1f);
            case SHELL -> pc.part().render(ps, buf.getBuffer(RenderType.entityTranslucent(SHELL_TEX)), light, overlay, r, g, b, SHELL_ALPHA);
        }
        ps.popPose();
    }
}
