package com.eldenringcore.mixin;

import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The Lands Between is a designed map: its terrain (and the structure grid inside it) must be
 * the same in every world, so its chunk generator gets a fixed seed instead of the world seed.
 * The overworld and other dimensions keep the world seed.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapSeedMixin {

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getSeed()J"))
    private long eldenring$fixedLandsBetweenSeed(ServerLevel level) {
        return level.dimension() == ModWorldgen.LANDS_BETWEEN_LEVEL ? ModWorldgen.LANDS_BETWEEN_SEED : level.getSeed();
    }
}
