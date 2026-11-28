package com.eldenringcore.compat;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.combat.ExternalWeaponFilter;
import com.eldenringcore.config.EldenRingConfig;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

@JeiPlugin
public class EldenJeiPlugin implements IModPlugin {
    private static final ResourceLocation PLUGIN_UID =
            new ResourceLocation(EldenRingCore.MOD_ID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (!EldenRingConfig.isHideExternalModWeaponsEnabled()) {
            return;
        }

        IIngredientManager ingredientManager = jeiRuntime.getIngredientManager();
        List<ItemStack> toHide = new ArrayList<>();
        for (ItemStack stack : ingredientManager.getAllItemStacks()) {
            if (ExternalWeaponFilter.isHiddenExternalWeapon(stack)) {
                toHide.add(stack);
            }
        }

        if (!toHide.isEmpty()) {
            ingredientManager.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toHide);
            EldenRingCore.LOGGER.info("Hid {} external mod weapon stack(s) from JEI.", toHide.size());
        }
    }
}
