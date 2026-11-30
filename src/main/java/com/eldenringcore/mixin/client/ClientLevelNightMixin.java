package com.eldenringcore.mixin.client;

import com.eldenringcore.client.EnvironmentFog;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Liurnia is drawn as a moonlit night whatever the real time is: sky colour, clouds, stars and the
 * sky-light darkening read a time of day pulled towards midnight. Client display only; the server
 * clock, mob spawning and crops are untouched.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelNightMixin {

    @Redirect(method = {"getSkyColor", "getCloudColor", "getStarBrightness", "getSkyDarken"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getTimeOfDay(F)F"),
            require = 0)
    private float eldenring$liurniaNight(ClientLevel level, float partialTick) {
        return EnvironmentFog.displayedTimeOfDay(level.getTimeOfDay(partialTick));
    }
}
