package io.github.rpgclasses.content;

import io.github.rpgclasses.server.Allies;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Objetivos de los efectos automáticos de zona (círculos, muros, auras): enemigos según el sistema de aliados que,
 * además, son monstruos, jugadores enemigos o mobs que van a por el jugador o a por un aliado suyo. Así un aura no
 * frena ni quema a los animales ni a los aldeanos que pasan por allí.
 */
public final class Hostility {
    private Hostility() {
    }

    public static boolean hostile(ServerPlayer p, LivingEntity e) {
        if (e == null || e == p || !e.isAlive() || !Allies.isEnemy(p, e)) return false;
        if (e instanceof Enemy || e instanceof Player) return true;
        return e instanceof Mob mob && mob.getTarget() != null && (mob.getTarget() == p || Allies.isAlly(p, mob.getTarget()));
    }
}
