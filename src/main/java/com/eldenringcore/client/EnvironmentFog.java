package com.eldenringcore.client;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Atmosphere fog in the Lands Between (client only):
 * - Liurnia: always night (sky/light, see ClientLevelNightMixin) with pale blue mist, about 48 blocks of view.
 * - Deep caves (below Y=32, no sky light): dark fog, about 40 blocks of view.
 * - Mountaintops of the Giants above Y=110: white blizzard, about 56 blocks of view.
 * The fog eases in and out so crossing a border does not pop.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EnvironmentFog {
    private static final TagKey<Biome> GIANTS =
            TagKey.create(Registries.BIOME, new ResourceLocation(EldenRingCore.MOD_ID, "region_surface/giants"));
    private static final TagKey<Biome> LIURNIA =
            TagKey.create(Registries.BIOME, new ResourceLocation(EldenRingCore.MOD_ID, "region_surface/liurnia"));

    private static float mist;  // 0..1 Liurnia mist
    /** 0..1 how far the client sky of Liurnia is pulled towards midnight. */
    public static float liurniaNight;
    private static float dark;  // 0..1 deep cave darkness
    private static float blizzard;  // 0..1 Mountaintops snowstorm
    private static long lastTick = -1;

    private EnvironmentFog() {
    }

    private static void update(Entity camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || lastTick == mc.level.getGameTime()) {
            return;
        }
        lastTick = mc.level.getGameTime();
        boolean lb = mc.level.dimension().equals(ModWorldgen.LANDS_BETWEEN_LEVEL);
        BlockPos pos = camera.blockPosition();
        boolean wantMist = lb && mc.level.getBiome(pos).is(LIURNIA);
        boolean wantDark = lb && pos.getY() < 32 && mc.level.getBrightness(LightLayer.SKY, pos) == 0;
        mist = Mth.clamp(mist + (wantMist ? 0.01f : -0.02f), 0.0f, 1.0f);
        dark = Mth.clamp(dark + (wantDark ? 0.02f : -0.04f), 0.0f, 1.0f);
        boolean wantBlizzard = lb && pos.getY() > 110 && mc.level.getBiome(pos).is(GIANTS);
        blizzard = Mth.clamp(blizzard + (wantBlizzard ? 0.01f : -0.02f), 0.0f, 1.0f);
        liurniaNight = Mth.clamp(liurniaNight + (wantMist ? 0.01f : -0.01f), 0.0f, 1.0f);
    }

    /** Time of day as the client should draw it: pulled towards midnight (0.5) inside Liurnia. */
    public static float displayedTimeOfDay(float real) {
        if (liurniaNight <= 0.0f) {
            return real;
        }
        float k = liurniaNight * liurniaNight * (3.0f - 2.0f * liurniaNight);
        return real + (0.5f - real) * k;
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        update(event.getCamera().getEntity());
        float strength = Math.max(Math.max(mist, dark), blizzard);
        if (strength <= 0.0f) {
            return;
        }
        float targetFar = blizzard >= Math.max(mist, dark) ? 56.0f : dark >= mist ? 40.0f : 48.0f;
        float far = Mth.lerp(strength, event.getFarPlaneDistance(), Math.min(event.getFarPlaneDistance(), targetFar));
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), far * 0.1f));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (dark > 0.0f) {
            float k = 1.0f - 0.85f * dark;
            event.setRed(event.getRed() * k);
            event.setGreen(event.getGreen() * k);
            event.setBlue(event.getBlue() * k);
        }
        if (blizzard > 0.0f) {
            event.setRed(Mth.lerp(blizzard * 0.7f, event.getRed(), 0.82f));
            event.setGreen(Mth.lerp(blizzard * 0.7f, event.getGreen(), 0.85f));
            event.setBlue(Mth.lerp(blizzard * 0.7f, event.getBlue(), 0.90f));
        }
        if (mist > 0.0f) {
            event.setRed(Mth.lerp(mist * 0.6f, event.getRed(), 0.55f));
            event.setGreen(Mth.lerp(mist * 0.6f, event.getGreen(), 0.62f));
            event.setBlue(Mth.lerp(mist * 0.6f, event.getBlue(), 0.80f));
        }
    }
}
