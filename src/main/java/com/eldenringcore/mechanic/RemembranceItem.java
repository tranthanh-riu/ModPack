package com.eldenringcore.mechanic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Supplier;

/**
 * A boss's Remembrance: dropped once per nearby player when the boss dies, and crafted (with a few
 * vanilla materials) into that boss's weapon. The tooltip lists what it can become.
 */
public class RemembranceItem extends Item {
    private final List<Supplier<? extends Item>> weapons;

    public RemembranceItem(Properties properties, List<Supplier<? extends Item>> weapons) {
        super(properties);
        this.weapons = weapons;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.eldenring_core.remembrance").withStyle(ChatFormatting.GRAY));
        for (Supplier<? extends Item> w : weapons) {
            tooltip.add(Component.literal(" • ").append(w.get().getDescription()).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.eldenring_core.remembrance.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
