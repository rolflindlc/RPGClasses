package io.github.rpgclasses.client;

import io.github.rpgclasses.core.progression.Loadout;
import net.minecraft.client.gui.screens.Screen;

import java.util.Set;

/**
 * Teclas propias de clase (G del Maestro del Giro, del Druida y del Ingeniero). Si la clase principal y la segunda
 * tienen cada una una de estas teclas, chocarían: la de la principal funciona sola y la de la segunda con Mayús.
 * Si solo una de las dos tiene tecla propia, funciona sin Mayús.
 */
public final class ClassKeys {
    private static final Set<String> KEYED = Set.of(
            "rites_and_paths:spin_master", "rites_and_paths:druid", "rites_and_paths:engineer");

    /** ¿Debe aceptarse ahora la tecla de esta clase? Con Mayús ya pulsado se decide por la clase que choca. */
    public static boolean accepts(String classId) {
        Loadout l = ClientClassAccess.loadout();
        if (!l.hasClass(classId)) return false;
        boolean primaryKeyed = l.hasPrimary() && KEYED.contains(l.primary().id());
        boolean secondaryKeyed = l.hasSecondary() && l.hasClass(l.secondary().id()) && KEYED.contains(l.secondary().id());
        if (!(primaryKeyed && secondaryKeyed)) return true;
        boolean isPrimary = classId.equals(l.primary().id());
        return isPrimary != Screen.hasShiftDown();
    }

    private ClassKeys() {}
}
