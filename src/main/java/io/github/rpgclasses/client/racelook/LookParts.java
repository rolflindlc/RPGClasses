package io.github.rpgclasses.client.racelook;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

import java.util.List;
import java.util.function.Consumer;

/**
 * Tipos de las piezas de los rasgos visuales y utilidades para construir su geometría en código (cajas en píxeles
 * del modelo, como los modelos vanilla). Todas usan la misma textura casi blanca, teñida con el color de la ranura.
 */
public final class LookParts {
    private LookParts() {}

    /** Cómo se pinta una pieza. */
    public enum Role {
        /** Opaca, con el color de la ranura. */
        SOLID,
        /** Brilla en la oscuridad (luz completa), con el color de la ranura. */
        GLOW,
        /** Gelatina translúcida del Slime. */
        SHELL
    }

    /** Lado: las piezas pares se dibujan en su hueso y reflejadas en el del otro lado. */
    public enum Side { CENTER, PAIR, RIGHT_ONLY, LEFT_ONLY }

    /**
     * Animación ligera, calculada al dibujar alrededor del ancla de la pieza: colas que se mecen a los lados y arriba y
     * abajo (más al andar), vaivén del halo, aleteo, tirón de orejas de vez en cuando, aletas que ondean, pelo que se
     * balancea al andar y gelatina que tiembla.
     */
    public enum Anim { NONE, TAIL_SWAY, BOB, FLAP, EAR_TWITCH, FIN_FLUTTER, HAIR_SWAY, JELLY }

    /**
     * Una pieza: geometría pegada a un hueso. {@code anchor} es el punto (en píxeles del hueso) alrededor del cual se
     * aplican los ajustes finos del jugador. {@code underChest}: se oculta con peto (piezas sobre el pecho).
     */
    public record Piece(Bone bone, ModelPart part, Role role, Side side, float ax, float ay, float az, boolean underChest, Anim anim) {
        public Piece withRole(Role r) {
            return new Piece(bone, part, r, side, ax, ay, az, underChest, anim);
        }
    }

    /** Efecto de partículas de una forma (cola en llamas, neblina). */
    public enum Fx { NONE, FLAME_TAIL, MIST, WISPS, SOOT }

    /** Una forma elegible de una ranura. */
    public record Variant(String id, List<Piece> pieces, Fx fx) {}

    /** De dónde sale el color por defecto de una ranura. */
    public enum ColorSource { SKIN, HAIR, FIXED }

    /**
     * Ranura de una raza (orejas, cuernos...): sus formas y la fuente de color por defecto. {@code transformOnly}: solo
     * se ve durante la Transformación Celestial del Aasimar (sus alas).
     */
    public record SlotDef(String id, ColorSource source, List<Variant> variants, boolean transformOnly) {
        public Variant variant(String vid) {
            if (vid != null) for (Variant v : variants) if (v.id().equals(vid)) return v;
            return null;
        }
    }

    // ------------------------------------------------------------------ geometría

    private static int counter;

    /** Hornea una pieza: {@code build} añade hijos a la raíz. */
    public static ModelPart bake(Consumer<PartDefinition> build) {
        MeshDefinition mesh = new MeshDefinition();
        build.accept(mesh.getRoot());
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static float rad(float deg) {
        return deg * ((float) Math.PI / 180f);
    }

    /** Hijo con posición y giro (grados) y una o más cajas: grupos de 6 números x, y, z, ancho, alto, fondo. */
    public static PartDefinition add(PartDefinition parent, float x, float y, float z, float rx, float ry, float rz, float... boxes) {
        return addInflated(parent, 0f, x, y, z, rx, ry, rz, boxes);
    }

    public static PartDefinition addInflated(PartDefinition parent, float inflate, float x, float y, float z, float rx, float ry, float rz, float... boxes) {
        CubeListBuilder b = CubeListBuilder.create().texOffs(0, 0);
        for (int i = 0; i + 5 < boxes.length; i += 6) {
            if (inflate != 0f) b.addBox(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5], new CubeDeformation(inflate));
            else b.addBox(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]);
        }
        return parent.addOrReplaceChild("p" + (counter++), b, PartPose.offsetAndRotation(x, y, z, rad(rx), rad(ry), rad(rz)));
    }

    /**
     * Cadena de segmentos (cuernos, colas): cada uno nace al final del anterior con el giro indicado (grados), y su
     * grosor pasa de {@code t0} a {@code t1}. {@code up}: los segmentos crecen hacia arriba (−y); si no, hacia atrás (+z).
     * Devuelve el último segmento (para colgarle una punta).
     */
    public static PartDefinition chain(PartDefinition start, int n, float len, float t0, float t1, boolean up,
                                       float rx, float ry, float rz) {
        PartDefinition cur = start;
        for (int i = 0; i < n; i++) {
            float t = n == 1 ? t0 : t0 + (t1 - t0) * i / (n - 1);
            float h = t / 2f;
            float[] box = up ? new float[]{-h, -len, -h, t, len, t} : new float[]{-h, -h, 0, t, t, len};
            float ox = 0, oy = i == 0 ? 0 : (up ? -len : 0), oz = i == 0 ? 0 : (up ? 0 : len);
            cur = add(cur, ox, oy, oz, i == 0 ? 0 : rx, i == 0 ? 0 : ry, i == 0 ? 0 : rz, box);
        }
        return cur;
    }

    /** Pieza con todos los valores habituales. */
    public static Piece piece(Bone bone, Side side, float ax, float ay, float az, Consumer<PartDefinition> build) {
        return new Piece(bone, bake(build), Role.SOLID, side, ax, ay, az, false, Anim.NONE);
    }

    public static Piece glow(Bone bone, Side side, float ax, float ay, float az, Consumer<PartDefinition> build) {
        return new Piece(bone, bake(build), Role.GLOW, side, ax, ay, az, false, Anim.NONE);
    }

    public static Piece shell(Bone bone, Side side, Consumer<PartDefinition> build) {
        return new Piece(bone, bake(build), Role.SHELL, side, 0, 0, 0, false, Anim.NONE);
    }

    public static Piece anim(Piece p, Anim a) {
        return new Piece(p.bone(), p.part(), p.role(), p.side(), p.ax(), p.ay(), p.az(), p.underChest(), a);
    }

    public static Piece underChest(Piece p) {
        return new Piece(p.bone(), p.part(), p.role(), p.side(), p.ax(), p.ay(), p.az(), true, p.anim());
    }
}
