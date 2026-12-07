package io.github.rpgclasses.content.ranger;

import com.google.gson.JsonObject;
import io.github.rpgclasses.content.RangerPerks;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.DamagePipeline;
import io.github.rpgclasses.server.DebugLog;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Volea (Ranger, nivel 10; revisión de balance del 07-12-2026): la primera activa del Ranger.
 * <p>
 * Al pulsarla, durante {@code armed_seconds} (8 s) el siguiente disparo de arco o ballesta sale en abanico de
 * {@code arrows} (5) flechas separadas {@code spread_degrees} (8°), cada una al {@code arrow_damage} (60 %) del daño.
 * Gasta {@code arrow_cost} (3) flechas: la del disparo y las demás del inventario, como las buscaría el arma; con menos
 * munición el abanico es menor (cada flecha que falta quita dos del abanico). Con Infinidad y flechas normales, o en
 * creativo, no gasta más.
 * <p>
 * Las flechas de más son copias de la disparada (tipo, poción, fuego, bonus de arco, muro, perks y Tiro Recto) y no se
 * pueden recoger. Se copian cuando {@link DamagePipeline} ya ha grabado su factor de daño (prioridad baja).
 */
public final class Volley {
    public static final String VOLLEY = Ids.NS + ":volley";
    private static final String TAG_COPY = "rites_and_paths.volley_copy";

    /** Jugador -> tick de juego hasta el que la Volea está preparada. */
    private static final Map<UUID, Long> ARMED = SessionState.track(new HashMap<>());

    public static void register() {
        AbilityService.register(VOLLEY, Volley::arm);
    }

    private static boolean arm(ServerPlayer player, JsonObject params) {
        ARMED.put(player.getUUID(), player.level().getGameTime() + AbilityService.ticks(params, "armed_seconds", 8));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_QUICK_CHARGE_3,
                SoundSource.PLAYERS, 0.9f, 1.1f);
        player.displayClientMessage(Component.translatable("msg.rites_and_paths.volley.armed"), true);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onArrow(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow instanceof ThrownTrident) return;
        CompoundTag data = arrow.getPersistentData();
        if (data.getBoolean(TAG_COPY) || !data.contains("rites_and_paths.factor")) return; // copia, o sin pasar por el mod
        if (!(arrow.getOwner() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        Long until = ARMED.remove(player.getUUID());
        if (until == null || level.getGameTime() > until) return;

        JsonObject p = AbilityService.params(VOLLEY);
        int arrows = Math.max(1, (int) Math.round(AbilityService.number(p, "arrows", 5)));
        int cost = Math.max(1, (int) Math.round(AbilityService.number(p, "arrow_cost", 3)));
        double spread = Math.toRadians(AbilityService.number(p, "spread_degrees", 8));
        // La flecha del disparo ya está pagada: el resto del coste paga las copias, en proporción.
        int extra = arrows - 1;
        if (cost > 1) {
            int paid = payArrows(player, cost - 1);
            extra = extra * paid / (cost - 1);
            if (paid < cost - 1) player.displayClientMessage(Component.translatable("msg.rites_and_paths.volley.short"), true);
        }
        DamagePipeline.scaleProjectileFactor(arrow, AbilityService.number(p, "arrow_damage", 0.6));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0f, 0.7f);
        if (extra <= 0) return;

        CompoundTag copyData = arrow.saveWithoutId(new CompoundTag());
        copyData.remove("UUID");
        Vec3 velocity = arrow.getDeltaMovement();
        for (int i = 1; i <= extra; i++) {
            // Alterna lados: +1, −1, +2, −2...
            double angle = spread * ((i + 1) / 2) * (i % 2 == 1 ? 1 : -1);
            Entity created = arrow.getType().create(level);
            if (!(created instanceof AbstractArrow copy)) return;
            copy.load(copyData);
            copy.setOwner(player);
            copy.getPersistentData().putBoolean(TAG_COPY, true);
            copy.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            Vec3 v = velocity.yRot((float) angle);
            copy.setDeltaMovement(v);
            copy.setYRot((float) Math.toDegrees(Mth.atan2(v.x, v.z)));
            copy.setXRot((float) Math.toDegrees(Mth.atan2(v.y, v.horizontalDistance())));
            copy.yRotO = copy.getYRot();
            copy.xRotO = copy.getXRot();
            RangerPerks.copyStraight(arrow, copy);
            level.addFreshEntity(copy);
            DamagePipeline.trackFastArrow(copy);
        }
        DebugLog.event(player, "habilidad", "Volea: {} flechas de más", extra);
    }

    /** Gasta hasta {@code amount} flechas como lo haría el arma en la mano. Devuelve cuántas ha podido pagar. */
    private static int payArrows(ServerPlayer player, int amount) {
        if (player.getAbilities().instabuild) return amount;
        ItemStack weapon = player.getMainHandItem().getItem() instanceof ProjectileWeaponItem ? player.getMainHandItem()
                : player.getOffhandItem().getItem() instanceof ProjectileWeaponItem ? player.getOffhandItem()
                : new ItemStack(Items.BOW);
        boolean infinity = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.INFINITY_ARROWS, weapon) > 0;
        int paid = 0;
        while (paid < amount) {
            ItemStack ammo = player.getProjectile(weapon);
            if (ammo.isEmpty() || !ammo.is(ItemTags.ARROWS)) break;
            if (!(infinity && ammo.is(Items.ARROW))) {
                ammo.shrink(1);
                if (ammo.isEmpty()) player.getInventory().removeItem(ammo);
            }
            paid++;
        }
        return paid;
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ARMED.remove(event.getEntity().getUUID());
    }
}
