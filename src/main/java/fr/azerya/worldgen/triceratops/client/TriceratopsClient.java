package fr.azerya.worldgen.triceratops.client;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import fr.azerya.worldgen.AzeryaWorldgen;
import fr.azerya.worldgen.triceratops.TriceratopsEntity;
import fr.azerya.worldgen.triceratops.TriceratopsMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * Client entry point. The GeckoLib model resolves to
 * {@code assets/azerya_worldgen/geckolib/models/entity/triceratops.geo.json},
 * {@code geckolib/animations/entity/triceratops.animation.json} and
 * {@code textures/entity/triceratops.png} (V10 files, unchanged).
 */
public final class TriceratopsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(TriceratopsMod.TRICERATOPS, ctx ->
                new GeoEntityRenderer<TriceratopsEntity, LivingEntityRenderState>(ctx,
                        new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath(AzeryaWorldgen.ID, "triceratops"))) {
                    @Override
                    protected float getDeathMaxRotation(GeoRenderState state) {
                        // The V10 death clip lays the body down itself; skip vanilla's sideways tip-over.
                        return 0f;
                    }
                });
    }
}
