package fr.azerya.worldgen.triceratops;

import fr.azerya.worldgen.AzeryaWorldgen;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

/** Registers the adult Triceratops, its spawn egg, events and debug commands. */
public final class TriceratopsMod {
    public static final ResourceKey<EntityType<?>> ENTITY_KEY =
            ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(AzeryaWorldgen.ID, "triceratops"));
    public static final ResourceKey<Item> EGG_KEY =
            ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(AzeryaWorldgen.ID, "triceratops_spawn_egg"));

    /** Square hitbox (Minecraft limit): 2.0 wide, 2.2 tall; the V10 model is ~1.6 x 2.2 x 3.9 blocks. */
    public static final EntityType<TriceratopsEntity> TRICERATOPS = Registry.register(BuiltInRegistries.ENTITY_TYPE, ENTITY_KEY,
            EntityType.Builder.of(TriceratopsEntity::new, MobCategory.CREATURE)
                    .sized(2.0f, 2.2f)
                    .eyeHeight(1.9f)
                    .clientTrackingRange(10)
                    .build(ENTITY_KEY));

    public static final Item SPAWN_EGG = Registry.register(BuiltInRegistries.ITEM, EGG_KEY,
            new SpawnEggItem(new Item.Properties().setId(EGG_KEY).spawnEgg(TRICERATOPS)));

    public static final ResourceKey<Item> SCANNER_KEY =
            ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(AzeryaWorldgen.ID, "triceratops_scanner"));
    /** Right-click a Triceratops to read all its statistics and AI state. */
    public static final Item SCANNER = Registry.register(BuiltInRegistries.ITEM, SCANNER_KEY,
            new TriceratopsScannerItem(new Item.Properties().setId(SCANNER_KEY).stacksTo(1)));

    private TriceratopsMod() {}

    public static void init() {
        TriceratopsConfig.load(FabricLoader.getInstance().getConfigDir().resolve("azerya_triceratops.json"));
        FabricDefaultAttributeRegistry.register(TRICERATOPS, TriceratopsEntity.createAttributes());
        ResourceKey<CreativeModeTab> spawnEggs = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("spawn_eggs"));
        CreativeModeTabEvents.modifyOutputEvent(spawnEggs).register(output -> output.accept(SPAWN_EGG));
        ResourceKey<CreativeModeTab> tools = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("tools_and_utilities"));
        CreativeModeTabEvents.modifyOutputEvent(tools).register(output -> output.accept(SCANNER));

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof TriceratopsEntity t) HerdManager.of(level).onLoad(t);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof TriceratopsEntity t) {
                Entity.RemovalReason reason = t.getRemovalReason();
                HerdManager.of(level).onUnload(t, reason != null && reason.shouldDestroy());
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                TriceratopsCommands.register(dispatcher));
        AzeryaWorldgen.LOGGER.info("Triceratops V10 registered (GeckoLib)");
    }
}
