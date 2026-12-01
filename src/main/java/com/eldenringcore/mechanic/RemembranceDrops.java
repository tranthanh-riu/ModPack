package com.eldenringcore.mechanic;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.Map;

/**
 * Bosses drop their Remembrance: one for every player who took part (within {@link #SHARE_RADIUS}
 * blocks), so each player on a server can craft their own weapon. Works for the mod's own bosses and
 * for the region bosses from other mods (Ignis, Maledictus).
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID)
public final class RemembranceDrops {
    private static final double SHARE_RADIUS = 64.0;

    private static final Map<String, RegistryObject<Item>> BY_BOSS = Map.ofEntries(
            Map.entry("eldenring_core:margit", ModItems.REMEMBRANCE_OF_THE_FELL_OMEN),
            Map.entry("eldenring_core:rennala", ModItems.REMEMBRANCE_OF_THE_FULL_MOON_QUEEN),
            Map.entry("eldenring_core:radahn", ModItems.REMEMBRANCE_OF_THE_STARSCOURGE),
            Map.entry("eldenring_core:morgott", ModItems.REMEMBRANCE_OF_THE_OMEN_KING),
            Map.entry("eldenring_core:godfrey", ModItems.REMEMBRANCE_OF_HOARAH_LOUX),
            Map.entry("eldenring_core:mohg", ModItems.REMEMBRANCE_OF_THE_BLOOD_LORD),
            Map.entry("eldenring_core:rykard", ModItems.REMEMBRANCE_OF_THE_BLASPHEMOUS),
            Map.entry("eldenring_core:malenia", ModItems.REMEMBRANCE_OF_THE_ROT_GODDESS),
            Map.entry("eldenring_core:maliketh", ModItems.REMEMBRANCE_OF_THE_BLACK_BLADE),
            Map.entry("eldenring_core:radagon", ModItems.ELDEN_REMEMBRANCE),
            Map.entry("cataclysm:ignis", ModItems.REMEMBRANCE_OF_THE_FLAME_OF_RUIN),
            Map.entry("cataclysm:maledictus", ModItems.REMEMBRANCE_OF_THE_ACCURSED));

    private RemembranceDrops() {
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) {
            return;
        }
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(dead.getType());
        RegistryObject<Item> remembrance = id == null ? null : BY_BOSS.get(id.toString());
        if (remembrance == null) {
            return;
        }
        int players = 0;
        for (Player p : dead.level().players()) {
            if (!p.isSpectator() && p.distanceToSqr(dead) <= SHARE_RADIUS * SHARE_RADIUS) {
                players++;
            }
        }
        for (int i = 0; i < Math.max(1, players); i++) {
            ItemEntity drop = new ItemEntity(dead.level(), dead.getX(), dead.getY() + 0.5, dead.getZ(),
                    new ItemStack(remembrance.get()));
            drop.setDefaultPickUpDelay();
            drop.setUnlimitedLifetime();
            drop.setGlowingTag(true);
            event.getDrops().add(drop);
        }
    }
}
