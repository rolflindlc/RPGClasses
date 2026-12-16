package io.github.rpgclasses.client.racelook;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.client.forgeevent.PatchedRenderersEvent;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer;
import yesman.epicfight.client.renderer.patched.layer.PatchedLayer;
import yesman.epicfight.client.world.capabilites.entitypatch.player.AbstractClientPlayerPatch;

import java.util.List;

/**
 * Rasgos visuales con Epic Fight: el jugador se dibuja con su malla animada, así que la capa vanilla se sustituye por
 * esta, que pega cada pieza a su articulación. La malla bípeda de Epic Fight está en el mismo espacio que el modelo
 * vanilla girado (x y y invertidos, pies en 0, 24 píxeles = 1,5 bloques), así que una pieza en píxeles de una parte
 * vanilla se lleva al hueso con: pose de la articulación × inversa de su pose de reposo × ese cambio de ejes × la
 * posición de reposo de la parte vanilla. Solo se carga si Epic Fight está instalado.
 */
public final class RaceLookEpicFight {
    private RaceLookEpicFight() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void init(IEventBus modBus) {
        modBus.addListener((PatchedRenderersEvent.Modify event) -> {
            if (event.get(EntityType.PLAYER) instanceof PatchedLivingEntityRenderer r) {
                r.addPatchedLayerAlways(RaceLookLayer.class, new Layer());
            }
        });
    }

    static final class Layer extends PatchedLayer<AbstractClientPlayer, AbstractClientPlayerPatch<AbstractClientPlayer>,
            PlayerModel<AbstractClientPlayer>, RaceLookLayer> {
        @Override
        protected void renderLayer(AbstractClientPlayerPatch<AbstractClientPlayer> patch, AbstractClientPlayer p, RaceLookLayer layer,
                                   PoseStack ps, MultiBufferSource buf, int light, OpenMatrix4f[] poses, float bob, float yRot,
                                   float xRot, float pt) {
            if (layer == null || patch == null) return;
            List<RaceLookClient.Active> act = RaceLookClient.active(p);
            if (act.isEmpty()) return;
            Armature armature = patch.getArmature();
            PlayerModel<AbstractClientPlayer> model = layer.getParentModel();
            for (Bone bone : RaceLookLayer.bodyBones()) {
                if (RaceLookLayer.skipBone(p, bone)) continue;
                Joint joint = armature.searchJointByName(bone.joint);
                ModelPart part = RaceLookLayer.vanillaPart(model, bone);
                if (joint == null || part == null || joint.getId() >= poses.length) continue;
                PartPose rest = part.getInitialPose();
                ps.pushPose();
                MathUtils.mulStack(ps, poses[joint.getId()]);
                MathUtils.mulStack(ps, joint.getToOrigin());
                ps.translate(0f, 1.5f, 0f);
                ps.scale(-1f, -1f, 1f);
                ps.translate(rest.x / 16f, rest.y / 16f, rest.z / 16f);
                RaceLookLayer.drawBone(bone, act, p, ps, buf, light, pt);
                ps.popPose();
            }
        }
    }
}
