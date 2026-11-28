package com.eldenringcore.mixin;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.combat.ExternalWeaponFilter;
import com.eldenringcore.config.EldenRingConfig;
import com.google.gson.JsonElement;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin {

    @Shadow
    public abstract Collection<Recipe<?>> getRecipes();

    @Shadow
    public abstract void replaceRecipes(Iterable<Recipe<?>> recipes);

    @Inject(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("TAIL")
    )
    private void eldenring$filterExternalWeaponRecipes(
            Map<ResourceLocation, JsonElement> object,
            ResourceManager resourceManager,
            ProfilerFiller profiler,
            CallbackInfo ci
    ) {
        if (!EldenRingConfig.isHideExternalModWeaponsEnabled()) {
            return;
        }

        Collection<Recipe<?>> allRecipes = this.getRecipes();
        List<Recipe<?>> kept = new ArrayList<>(allRecipes.size());
        int removed = 0;

        for (Recipe<?> recipe : allRecipes) {
            boolean hide = false;
            try {
                ItemStack result = recipe.getResultItem(RegistryAccess.EMPTY);
                hide = ExternalWeaponFilter.isHiddenExternalWeapon(result);
            } catch (Throwable ignored) {
                // Dynamic recipes that need full RegistryAccess are kept as-is.
            }

            if (hide) {
                removed++;
            } else {
                kept.add(recipe);
            }
        }

        if (removed > 0) {
            this.replaceRecipes(kept);
            EldenRingCore.LOGGER.info("Hid {} external mod weapon recipe(s) (hideExternalModWeapons=true).", removed);
        }
    }
}
