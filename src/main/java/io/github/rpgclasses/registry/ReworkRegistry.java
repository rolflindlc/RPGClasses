package io.github.rpgclasses.registry;

import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.content.barbarian.Larva;
import io.github.rpgclasses.content.ranger.RopeArrow;
import io.github.rpgclasses.content.ranger.RopeArrowItem;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Objetos y entidades de las subclases rehechas tras la prueba de juego (29-11-2026): Flecha Garfio y Huésped. */
public final class ReworkRegistry {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RpgClasses.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RpgClasses.MODID);

    public static final RegistryObject<Item> ROPE_ARROW = ITEMS.register("rope_arrow", () -> new RopeArrowItem(new Item.Properties()));

    public static final RegistryObject<EntityType<RopeArrow>> ROPE_ARROW_ENTITY = ENTITIES.register("rope_arrow",
            () -> EntityType.Builder.<RopeArrow>of(RopeArrow::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(4)
                    .updateInterval(20).build(RpgClasses.MODID + ":rope_arrow"));

    public static final RegistryObject<EntityType<Larva>> LARVA = ENTITIES.register("parasite_larva",
            () -> EntityType.Builder.<Larva>of(Larva::new, MobCategory.MISC).sized(0.4f, 0.3f).clientTrackingRange(8)
                    .build(RpgClasses.MODID + ":parasite_larva"));

    private ReworkRegistry() {
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(LARVA.get(), Larva.attributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(ROPE_ARROW);
        });
    }
}
