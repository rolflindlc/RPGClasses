package io.github.rpgclasses.content.ranger;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Flecha de cuerda: la dispara cualquier arco o ballesta (está en la etiqueta minecraft:arrows). */
public class RopeArrowItem extends ArrowItem {
    public RopeArrowItem(Properties properties) {
        super(properties);
    }

    @Override
    public AbstractArrow createArrow(Level level, ItemStack stack, LivingEntity shooter) {
        return new RopeArrow(level, shooter);
    }
}
