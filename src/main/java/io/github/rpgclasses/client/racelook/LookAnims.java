package io.github.rpgclasses.client.racelook;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;

/**
 * Animaciones ligeras de los rasgos visuales (pedidas el 16-12-2026). Se aplican alrededor del ancla de la pieza, que
 * es su punto de unión al cuerpo, y en las piezas pares el lado izquierdo va reflejado, así que se mueven en espejo.
 * Cada jugador lleva un desfase propio para que dos jugadores de la misma raza no se muevan a la vez.
 */
final class LookAnims {
    private LookAnims() {}

    static void apply(LookParts.Anim anim, AbstractClientPlayer p, PoseStack ps, float pt) {
        if (anim == LookParts.Anim.NONE) return;
        float t = p.tickCount + pt + phase(p);
        float speed = Math.min(1f, p.walkAnimation.speed(pt));
        float walk = p.walkAnimation.position(pt) * 0.6662f;
        switch (anim) {
            case TAIL_SWAY -> {
                // A los lados despacio y arriba y abajo con otro ritmo; al andar se mece con el paso y se levanta un poco.
                float yaw = Mth.sin(t * 0.09f) * 0.18f + Mth.sin(walk) * 0.3f * speed;
                float pitch = Mth.sin(t * 0.063f + 1.3f) * 0.1f + speed * 0.15f + Mth.cos(walk * 2f) * 0.06f * speed;
                ps.mulPose(Axis.YP.rotation(yaw));
                ps.mulPose(Axis.XP.rotation(pitch));
            }
            case BOB -> ps.translate(0f, Mth.sin(t * 0.08f) * 0.03f, 0f);
            case FLAP -> ps.mulPose(Axis.YP.rotation(Mth.sin(t * 0.25f) * 0.3f));
            case EAR_TWITCH -> {
                // Un tirón rápido hacia atrás cada 4-7 s (cada jugador a su ritmo), y algo de vaivén al andar.
                int cycle = 80 + Math.floorMod(p.getId() * 37, 60);
                float k = (t % cycle);
                float twitch = k < 6f ? Mth.sin(k / 6f * (float) Math.PI) * 0.35f : 0f;
                ps.mulPose(Axis.YP.rotation(twitch));
                ps.mulPose(Axis.ZP.rotation(Mth.cos(walk * 2f) * 0.05f * speed - twitch * 0.3f));
            }
            case FIN_FLUTTER -> ps.mulPose(Axis.YP.rotation(Mth.sin(t * 0.22f) * 0.12f + Mth.sin(walk) * 0.08f * speed));
            case HAIR_SWAY -> {
                ps.mulPose(Axis.XP.rotation(speed * 0.25f + Mth.sin(t * 0.07f) * 0.04f + Mth.cos(walk * 2f) * 0.05f * speed));
                ps.mulPose(Axis.ZP.rotation(Mth.sin(walk) * 0.08f * speed));
            }
            case JELLY -> {
                float w = Mth.sin(t * 0.3f) * (0.02f + 0.03f * speed);
                ps.scale(1f - w * 0.5f, 1f + w, 1f - w * 0.5f);
            }
            default -> {}
        }
    }

    private static float phase(AbstractClientPlayer p) {
        return Math.floorMod(p.getUUID().hashCode(), 1000);
    }
}
