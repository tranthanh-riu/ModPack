package com.eldenringcore.registry;

import com.eldenringcore.EldenRingCore;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Region climate meters (0-100) of the player. They are synced attributes, so the client HUD
 * (HazardBarsOverlay) gets the values through the vanilla attribute packet, no custom network.
 */
public final class ModAttributes {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(ForgeRegistries.ATTRIBUTES, EldenRingCore.MOD_ID);

    public static final RegistryObject<Attribute> HEAT = meter("heat");
    public static final RegistryObject<Attribute> COLD = meter("cold");
    public static final RegistryObject<Attribute> ROT = meter("rot");

    private ModAttributes() {
    }

    private static RegistryObject<Attribute> meter(String name) {
        return ATTRIBUTES.register("hazard_" + name, () ->
                new RangedAttribute("attribute.name." + EldenRingCore.MOD_ID + ".hazard_" + name, 0.0, 0.0, 100.0)
                        .setSyncable(true));
    }

    public static void addToPlayer(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, HEAT.get());
        event.add(EntityType.PLAYER, COLD.get());
        event.add(EntityType.PLAYER, ROT.get());
    }
}
