package com.eldenringcore.client;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModAttributes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Supplier;

/**
 * Elden Ring style build-up bars for the region climate (Heat / Cold / Scarlet Rot): an icon and
 * a thin bar above the hotbar that fills smoothly, flashes when full and fades out when empty.
 * Values come from the synced ModAttributes meters.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HazardBarsOverlay {
    private static final int BAR_W = 82;
    private static final int BAR_H = 5;

    private record Meter(Supplier<Attribute> attribute, ItemStack icon, int dark, int light) {
    }

    private static final Meter[] METERS = {
            new Meter(ModAttributes.HEAT, new ItemStack(Items.MAGMA_CREAM), 0xFF8A2A00, 0xFFFFB347),
            new Meter(ModAttributes.COLD, new ItemStack(Items.SNOWBALL), 0xFF1F4F7A, 0xFFBFE9FF),
            new Meter(ModAttributes.ROT, new ItemStack(Items.CRIMSON_FUNGUS), 0xFF5A0A12, 0xFFE0405A),
    };
    private static final float[] SHOWN = new float[METERS.length];
    private static final float[] ALPHA = new float[METERS.length];
    private static long lastNanos;

    private HazardBarsOverlay() {
    }

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "hazard_bars", (gui, g, partialTick, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui) {
                return;
            }
            render(g, mc.player, width, height);
        });
    }

    private static void render(GuiGraphics g, Player player, int width, int height) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;

        int x = width / 2 - (BAR_W + 12) / 2;
        int y = height - 58 - (player.isCreative() ? 0 : 10);
        for (int i = 0; i < METERS.length; i++) {
            Meter m = METERS[i];
            AttributeInstance inst = player.getAttribute(m.attribute().get());
            float target = inst == null ? 0.0f : (float) inst.getValue();
            // Ease towards the server value: the bar creeps up instead of jumping every half second.
            SHOWN[i] += (target - SHOWN[i]) * Math.min(1.0f, dt * 4.0f);
            ALPHA[i] = Mth.clamp(ALPHA[i] + (target > 0.5f ? dt * 3.0f : -dt * 1.5f), 0.0f, 1.0f);
            if (ALPHA[i] <= 0.01f) {
                continue;
            }
            drawMeter(g, m, SHOWN[i], ALPHA[i], x, y);
            y -= 11;
        }
    }

    private static void drawMeter(GuiGraphics g, Meter m, float value, float alpha, int x, int y) {
        int a = (int) (alpha * 255) << 24;
        int bx = x + 12;
        int by = y + 2;
        // Frame: dark backing with a thin aged-gold rim.
        g.fill(bx - 1, by - 1, bx + BAR_W + 1, by + BAR_H + 1, a | 0x8C7A4A);
        g.fill(bx, by, bx + BAR_W, by + BAR_H, a | 0x14100C);

        int filled = Math.round(BAR_W * Mth.clamp(value / 100.0f, 0.0f, 1.0f));
        if (filled > 0) {
            boolean full = value >= 99.5f;
            float pulse = full ? 0.5f + 0.5f * Mth.sin((System.currentTimeMillis() % 100000L) / 120.0f) : 0.0f;
            int dark = blend(m.dark(), 0xFFFFFFFF, pulse * 0.35f);
            int light = blend(m.light(), 0xFFFFFFFF, pulse * 0.35f);
            g.fillGradient(bx, by, bx + filled, by + BAR_H, a | (light & 0xFFFFFF), a | (dark & 0xFFFFFF));
            // Bright leading edge, like the Elden Ring build-up meter.
            g.fill(bx + filled - 1, by, bx + filled, by + BAR_H, a | 0xFFF2D0);
        }

        g.pose().pushPose();
        g.pose().translate(x, y - 1, 0);
        g.pose().scale(0.6f, 0.6f, 1.0f);
        g.setColor(1.0f, 1.0f, 1.0f, alpha);
        g.renderItem(m.icon(), 0, 0);
        g.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        g.pose().popPose();
    }

    private static int blend(int c1, int c2, float t) {
        int r = (int) Mth.lerp(t, (c1 >> 16) & 0xFF, (c2 >> 16) & 0xFF);
        int gr = (int) Mth.lerp(t, (c1 >> 8) & 0xFF, (c2 >> 8) & 0xFF);
        int b = (int) Mth.lerp(t, c1 & 0xFF, c2 & 0xFF);
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }
}
