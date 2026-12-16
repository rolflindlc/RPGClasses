package io.github.rpgclasses.client.racelook;

/**
 * Hueso al que va pegada una pieza. Con el modelo vanilla cada uno es una parte del {@code PlayerModel}; con Epic
 * Fight, una articulación de su esqueleto (las piezas del antebrazo y la espinilla siguen al codo y a la rodilla).
 * {@link #HORSE} es el lomo del cuerpo de caballo del Centauro y solo lo dibuja {@code CentaurRender}.
 */
public enum Bone {
    HEAD("Head"),
    BODY_UPPER("Chest"),
    BODY_LOWER("Torso"),
    R_ARM("Arm_R"),
    R_FOREARM("Hand_R"),
    L_ARM("Arm_L"),
    L_FOREARM("Hand_L"),
    R_LEG("Thigh_R"),
    R_SHIN("Leg_R"),
    L_LEG("Thigh_L"),
    L_SHIN("Leg_L"),
    HORSE(null);

    /** Nombre de la articulación del esqueleto bípedo de Epic Fight. */
    public final String joint;

    Bone(String joint) {
        this.joint = joint;
    }

    /** El hueso del otro lado (las piezas pares se dibujan reflejadas en él). */
    public Bone mirror() {
        return switch (this) {
            case R_ARM -> L_ARM;
            case L_ARM -> R_ARM;
            case R_FOREARM -> L_FOREARM;
            case L_FOREARM -> R_FOREARM;
            case R_LEG -> L_LEG;
            case L_LEG -> R_LEG;
            case R_SHIN -> L_SHIN;
            case L_SHIN -> R_SHIN;
            default -> this;
        };
    }

    public boolean arm() {
        return this == R_ARM || this == L_ARM || this == R_FOREARM || this == L_FOREARM;
    }
}
