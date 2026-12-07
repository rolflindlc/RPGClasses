package io.github.rpgclasses.mixin.client;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Centauro y Coloso Porteador: la mira no puede apuntar a los jinetes que llevas encima.
 *
 * <p>Vanilla elige sin más una entidad cuya caja contiene la cámara. Al Porteador el jinete le va sentado sobre los
 * hombros, con la cámara dentro de su caja, así que todos los clics iban a parar a él: no podía picar ni golpear a
 * nada de delante. Aquí se quitan de la búsqueda los pasajeros (directos o no) de la entidad de la cámara.
 */
@Mixin(GameRenderer.class)
public abstract class OwnRiderPickMixin {
    @ModifyArg(method = "pick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"),
            index = 4, require = 0)
    private Predicate<Entity> rites_and_paths$skipOwnRiders(Predicate<Entity> filter) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null || !camera.isVehicle()) return filter;
        return filter.and(e -> !camera.hasIndirectPassenger(e));
    }
}
