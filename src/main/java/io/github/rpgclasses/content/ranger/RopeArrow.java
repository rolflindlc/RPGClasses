package io.github.rpgclasses.content.ranger;

import io.github.rpgclasses.registry.ReworkRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Flecha de cuerda (Flecha Garfio del Ranger). Para cualquiera es una flecha normal; si la dispara un Ranger con la
 * subclase, al clavarse tira de él o del objetivo ({@link GrappleArrow}).
 */
public class RopeArrow extends AbstractArrow {
    public RopeArrow(EntityType<? extends RopeArrow> type, Level level) {
        super(type, level);
    }

    public RopeArrow(Level level, LivingEntity shooter) {
        super(ReworkRegistry.ROPE_ARROW_ENTITY.get(), shooter, level);
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(ReworkRegistry.ROPE_ARROW.get());
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!level().isClientSide) GrappleArrow.onBlock(this, hit.getLocation());
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!level().isClientSide && hit.getEntity() instanceof LivingEntity target) GrappleArrow.onEntity(this, target);
    }
}
