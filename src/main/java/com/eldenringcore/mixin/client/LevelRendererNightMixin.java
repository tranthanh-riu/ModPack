package com.eldenringcore.mixin.client;

import com.eldenringcore.client.EnvironmentFog;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Moves the sun/moon and sunrise glow to match the Liurnia night (see ClientLevelNightMixin). */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererNightMixin {

    @Redirect(method = "renderSky",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getTimeOfDay(F)F"),
            require = 0)
    private float eldenring$liurniaNight(ClientLevel level, float partialTick) {
        return EnvironmentFog.displayedTimeOfDay(level.getTimeOfDay(partialTick));
    }
}
