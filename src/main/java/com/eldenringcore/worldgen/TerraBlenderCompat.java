package com.eldenringcore.worldgen;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;

/**
 * Biome mods built on TerraBlender (Biomes O' Plenty, Regions Unexplored) add their surface rules
 * (volcano ash, snow, mud...) only to dimensions whose biome source is a MultiNoiseBiomeSource.
 * The Lands Between uses its own biome source, so without this its BOP/RU biomes would get
 * Terralith's default grass surface. Here the Lands Between noise settings are flagged as an
 * overworld-type region, which makes TerraBlender serve the combined surface rules for them.
 * Uses reflection so TerraBlender stays an optional dependency.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TerraBlenderCompat {
    private TerraBlenderCompat() {
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM)
                .get(ResourceKey.create(Registries.LEVEL_STEM, ModWorldgen.LANDS_BETWEEN_LEVEL.location()));
        if (stem == null || !(stem.generator() instanceof NoiseBasedChunkGenerator generator)) {
            return;
        }
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        try {
            Class<?> regionType = Class.forName("terrablender.api.RegionType");
            Object overworld = regionType.getField("OVERWORLD").get(null);
            Method set = Class.forName("terrablender.worldgen.IExtendedNoiseGeneratorSettings")
                    .getMethod("setRegionType", regionType);
            set.invoke(settings, overworld);
            EldenRingCore.LOGGER.info("Lands Between: TerraBlender surface rules enabled");
        } catch (ClassNotFoundException e) {
            // TerraBlender not installed: nothing to do.
        } catch (ReflectiveOperationException | ClassCastException e) {
            EldenRingCore.LOGGER.warn("Lands Between: could not enable TerraBlender surface rules", e);
        }
    }
}
