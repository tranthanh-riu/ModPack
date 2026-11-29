package com.eldenringcore.client;

import com.eldenringcore.EldenRingCore;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.controls.ControlsScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Adds an "Elden Ring controls" button to the pause menu and to Options → Controls. */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ControlsMenuButtons {
    private ControlsMenuButtons() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        boolean pauseMenu = screen instanceof PauseScreen && !event.getListenersList().isEmpty();
        if (!pauseMenu && !(screen instanceof ControlsScreen)) {
            return;
        }
        event.addListener(Button.builder(Component.translatable("eldenring_core.controls.open"),
                        b -> screen.getMinecraft().setScreen(new EldenControlsScreen(screen)))
                .bounds(6, screen.height - 26, 140, 20)
                .build());
    }
}
