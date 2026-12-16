package io.github.rpgclasses.core;

import io.github.rpgclasses.content.race.look.RaceLook;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Personalización de los rasgos visuales de raza: se guarda solo lo cambiado y lo que manda el cliente se acota. */
public class RaceLookTest {
    @Test
    public void roundTripKeepsChanges() {
        RaceLook look = new RaceLook();
        look.hidden = true;
        RaceLook.Slot ears = look.edit("ears");
        ears.variant = "swept";
        ears.colorMode = RaceLook.ColorMode.CUSTOM;
        ears.color = 0x12AB34;
        ears.x = 1.5f;
        ears.pitch = -10f;
        ears.scale = 1.1f;
        look.edit("ear_jewel"); // sin cambios: no se guarda
        RaceLook back = RaceLook.load(look.save());
        assertTrue(back.hidden);
        assertEquals(1, back.slots.size());
        RaceLook.Slot s = back.slot("ears");
        assertEquals("swept", s.variant);
        assertEquals(RaceLook.ColorMode.CUSTOM, s.colorMode);
        assertEquals(0x12AB34, s.color);
        assertEquals(1.5f, s.x, 1e-6);
        assertEquals(-10f, s.pitch, 1e-6);
        assertEquals(1.1f, s.scale, 1e-6);
    }

    @Test
    public void clampsWhatTheClientSends() {
        CompoundTag slot = new CompoundTag();
        slot.putFloat("x", 50f);
        slot.putFloat("y", Float.NaN);
        slot.putFloat("p", -90f);
        slot.putFloat("k", 9f);
        slot.putByte("cm", (byte) 42);
        slot.putString("v", "x".repeat(200));
        CompoundTag slots = new CompoundTag();
        slots.put("ears", slot);
        for (int i = 0; i < 20; i++) slots.put("s" + i, new CompoundTag());
        CompoundTag root = new CompoundTag();
        root.put("slots", slots);
        RaceLook l = RaceLook.load(root);
        assertTrue(l.slots.size() <= RaceLook.MAX_SLOTS);
        RaceLook.Slot s = l.slot("ears");
        if (s != null) {
            assertEquals(RaceLook.MAX_OFFSET, s.x, 1e-6);
            assertEquals(0f, s.y, 1e-6);
            assertEquals(-RaceLook.MAX_ANGLE, s.pitch, 1e-6);
            assertEquals(RaceLook.MAX_SCALE, s.scale, 1e-6);
            assertEquals(RaceLook.ColorMode.DEFAULT, s.colorMode);
            assertNull(s.variant);
        }
        assertFalse(RaceLook.load(new CompoundTag()).hidden);
    }
}
