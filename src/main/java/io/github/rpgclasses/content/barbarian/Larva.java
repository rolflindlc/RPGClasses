package io.github.rpgclasses.content.barbarian;

import io.github.rpgclasses.content.Hostility;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.level.Level;

/**
 * Larva del nido del Huésped de la Plaga: sale del animal parasitado al morir y ataca a los enemigos de su dueño unos
 * segundos. Se dibuja como un pez plateado, pero no se esconde en la piedra ni despierta a otros.
 */
public class Larva extends Silverfish implements OwnableEntity {
    private UUID owner;
    private int lifetime = 400;

    public Larva(EntityType<? extends Larva> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 6).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 2);
    }

    void setup(ServerPlayer owner, int lifetimeTicks) {
        this.owner = owner.getUUID();
        this.lifetime = lifetimeTicks;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2, false));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, this::isEnemy));
    }

    private boolean isEnemy(LivingEntity e) {
        ServerPlayer p = owner == null || getServer() == null ? null : getServer().getPlayerList().getPlayer(owner);
        return p != null && Hostility.hostile(p, e);
    }

    @Override
    public UUID getOwnerUUID() {
        return owner;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > lifetime) discard();
    }

    @Override
    public boolean isAlliedTo(net.minecraft.world.entity.Entity other) {
        return other.getUUID().equals(owner) || super.isAlliedTo(other);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
    }
}
