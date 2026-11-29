package com.eldenringcore.client;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.client.settings.KeyModifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Compact "Elden Ring controls" screen: only the keys that matter while playing the pack,
 * grouped, translated, with a reset button per row and a warning when a key really clashes.
 * The full vanilla/Controlling list stays reachable through the "All keys" button.
 */
public class EldenControlsScreen extends Screen {

    private record Row(String mapping, String label) {
    }

    private record Group(String title, List<Row> rows) {
    }

    private static final List<Group> GROUPS = List.of(
            new Group("eldenring_core.controls.group.combat", List.of(
                    new Row("key.epicfight.switch_mode", "eldenring_core.controls.switch_mode"),
                    new Row("key.epicfight.attack", "eldenring_core.controls.attack"),
                    new Row("key.epicfight.guard", "eldenring_core.controls.guard"),
                    new Row("key.epicfight.dodge", "eldenring_core.controls.dodge"),
                    new Row("key.epicfight.lock_on", "eldenring_core.controls.lock_on"),
                    new Row("key.epicfight.weapon_innate_skill", "eldenring_core.controls.innate_skill"),
                    new Row("key.eldenring_core.ash_of_war", "eldenring_core.controls.ash_of_war"),
                    new Row("key.epicfight.skill_gui", "eldenring_core.controls.skill_gui"))),
            new Group("eldenring_core.controls.group.movement", List.of(
                    new Row("key.jump", "eldenring_core.controls.jump"),
                    new Row("key.sprint", "eldenring_core.controls.sprint"),
                    new Row("key.sneak", "eldenring_core.controls.sneak"),
                    new Row("key.swapOffhand", "eldenring_core.controls.swap_offhand"),
                    new Row("key.inventory", "eldenring_core.controls.inventory"))),
            new Group("eldenring_core.controls.group.armor", List.of(
                    new Row("key.cataclysm.helmet_ability", "eldenring_core.controls.helmet"),
                    new Row("key.cataclysm.chestplate_ability", "eldenring_core.controls.chestplate"),
                    new Row("key.cataclysm.boots_ability", "eldenring_core.controls.boots"),
                    new Row("key.cataclysm.ability", "eldenring_core.controls.weapon_ability"))),
            new Group("eldenring_core.controls.group.map", List.of(
                    new Row("gui.xaero_open_map", "eldenring_core.controls.world_map"),
                    new Row("gui.xaero_waypoints_key", "eldenring_core.controls.waypoints"),
                    new Row("key.togglePerspective", "eldenring_core.controls.perspective"),
                    new Row("key.shouldersurfing.swap_shoulder", "eldenring_core.controls.swap_shoulder")))
    );

    /**
     * Overlaps Epic Fight is built around (it reads the same button as the vanilla action),
     * so they are not reported as conflicts.
     */
    private static final List<Set<String>> SHARED_ON_PURPOSE = List.of(
            Set.of("key.attack", "key.epicfight.attack", "key.epicfight.weapon_innate_skill"),
            Set.of("key.use", "key.epicfight.guard"),
            Set.of("key.jump", "key.epicfight.mover_skill"),
            Set.of("key.sneak", "key.epicfight.show_tooltip", "key.jade.show_details"),
            Set.of("key.pickItem", "key.epicfight.lock_on_shift_freely")
    );

    private final Screen parent;
    private KeyList list;
    @Nullable
    private KeyMapping selected;

    public EldenControlsScreen(Screen parent) {
        super(Component.translatable("eldenring_core.controls.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.list = new KeyList(this.minecraft, this.width, this.height, 32, this.height - 52);
        this.addWidget(this.list);

        int y = this.height - 28;
        int w = 110;
        int gap = 6;
        int x = this.width / 2 - (w * 3 + gap * 2) / 2;
        this.addRenderableWidget(Button.builder(Component.translatable("eldenring_core.controls.reset_all"), b -> {
            for (Group group : GROUPS) {
                for (Row row : group.rows()) {
                    KeyMapping mapping = find(row.mapping());
                    if (mapping != null) {
                        mapping.setToDefault();
                    }
                }
            }
            saveKeys();
        }).bounds(x, y, w, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("eldenring_core.controls.all_keys"),
                b -> this.minecraft.setScreen(new KeyBindsScreen(this, this.minecraft.options))
        ).bounds(x + w + gap, y, w, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> this.onClose())
                .bounds(x + (w + gap) * 2, y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        this.list.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(this.font, this.title, this.width / 2, 10, 0xE0B656);
        Component hint = this.selected != null
                ? Component.translatable("eldenring_core.controls.hint_waiting").withStyle(ChatFormatting.YELLOW)
                : Component.translatable("eldenring_core.controls.hint").withStyle(ChatFormatting.GRAY);
        g.drawCenteredString(this.font, hint, this.width / 2, this.height - 44, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.selected != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.selected = null;
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
                assign(KeyModifier.NONE, InputConstants.UNKNOWN);
            } else {
                InputConstants.Key key = InputConstants.getKey(keyCode, scanCode);
                KeyModifier modifier = KeyModifier.isKeyCodeModifier(key) ? KeyModifier.NONE : KeyModifier.getActiveModifier();
                assign(modifier, key);
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.selected != null) {
            assign(KeyModifier.getActiveModifier(), InputConstants.Type.MOUSE.getOrCreate(button));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    private void assign(KeyModifier modifier, InputConstants.Key key) {
        if (this.selected != null) {
            this.selected.setKeyModifierAndCode(modifier, key);
            this.selected = null;
            saveKeys();
        }
    }

    private void saveKeys() {
        KeyMapping.resetMapping();
        this.minecraft.options.save();
    }

    @Nullable
    private KeyMapping find(String name) {
        for (KeyMapping mapping : this.minecraft.options.keyMappings) {
            if (mapping.getName().equals(name)) {
                return mapping;
            }
        }
        return null;
    }

    /** Other bindings on the same key that would fire at the same time while playing. */
    private List<KeyMapping> conflictsOf(KeyMapping mapping) {
        List<KeyMapping> out = new ArrayList<>();
        if (mapping.isUnbound()) {
            return out;
        }
        for (KeyMapping other : this.minecraft.options.keyMappings) {
            if (other != mapping && mapping.same(other) && !sharedOnPurpose(mapping, other)) {
                out.add(other);
            }
        }
        return out;
    }

    private static boolean sharedOnPurpose(KeyMapping a, KeyMapping b) {
        for (Set<String> set : SHARED_ON_PURPOSE) {
            if (set.contains(a.getName()) && set.contains(b.getName())) {
                return true;
            }
        }
        return false;
    }

    private class KeyList extends ContainerObjectSelectionList<KeyList.Entry> {

        KeyList(Minecraft mc, int width, int height, int top, int bottom) {
            super(mc, width, height, top, bottom, 22);
            for (Group group : GROUPS) {
                List<KeyEntry> rows = new ArrayList<>();
                for (Row row : group.rows()) {
                    KeyMapping mapping = find(row.mapping());
                    if (mapping != null) {
                        rows.add(new KeyEntry(mapping, Component.translatable(row.label())));
                    }
                }
                if (!rows.isEmpty()) {
                    this.addEntry(new HeaderEntry(Component.translatable(group.title())));
                    rows.forEach(this::addEntry);
                }
            }
        }

        @Override
        public int getRowWidth() {
            return 320;
        }

        @Override
        protected int getScrollbarPosition() {
            return this.width / 2 + 170;
        }

        abstract class Entry extends ContainerObjectSelectionList.Entry<Entry> {
        }

        class HeaderEntry extends Entry {
            private final Component title;

            HeaderEntry(Component title) {
                this.title = title.copy().withStyle(ChatFormatting.BOLD);
            }

            @Override
            public void render(GuiGraphics g, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                g.drawString(EldenControlsScreen.this.font, this.title, left, top + 8, 0xE0B656);
            }

            @Override
            public List<? extends GuiEventListener> children() {
                return List.of();
            }

            @Override
            public List<? extends NarratableEntry> narratables() {
                return List.of();
            }
        }

        class KeyEntry extends Entry {
            private final KeyMapping mapping;
            private final Component label;
            private final Button keyButton;
            private final Button resetButton;

            KeyEntry(KeyMapping mapping, Component label) {
                this.mapping = mapping;
                this.label = label;
                this.keyButton = Button.builder(Component.empty(), b -> EldenControlsScreen.this.selected = mapping)
                        .bounds(0, 0, 110, 20).build();
                this.resetButton = Button.builder(Component.translatable("controls.reset"), b -> {
                    mapping.setToDefault();
                    EldenControlsScreen.this.saveKeys();
                }).bounds(0, 0, 50, 20).build();
            }

            @Override
            public void render(GuiGraphics g, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                g.drawString(EldenControlsScreen.this.font, this.label, left + 8, top + 6, 0xFFFFFF);

                boolean waiting = EldenControlsScreen.this.selected == this.mapping;
                List<KeyMapping> conflicts = conflictsOf(this.mapping);
                MutableComponent keyText = this.mapping.getTranslatedKeyMessage().copy();
                if (waiting) {
                    keyText = Component.literal("> ").append(keyText.withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
                            .append(" <").withStyle(ChatFormatting.YELLOW);
                } else if (!conflicts.isEmpty()) {
                    keyText = keyText.withStyle(ChatFormatting.RED);
                }
                this.keyButton.setMessage(keyText);
                if (!conflicts.isEmpty() && !waiting) {
                    MutableComponent tip = Component.translatable("eldenring_core.controls.conflict");
                    for (KeyMapping other : conflicts) {
                        tip.append("\n• ").append(Component.translatable(other.getName()));
                    }
                    this.keyButton.setTooltip(Tooltip.create(tip));
                } else {
                    this.keyButton.setTooltip(null);
                }

                int right = left + width;
                this.keyButton.setX(right - 110 - 4 - 50);
                this.keyButton.setY(top);
                this.keyButton.render(g, mouseX, mouseY, partialTick);
                this.resetButton.setX(right - 50);
                this.resetButton.setY(top);
                this.resetButton.active = !this.mapping.isDefault();
                this.resetButton.render(g, mouseX, mouseY, partialTick);
                if (!conflicts.isEmpty() && !waiting) {
                    g.fill(this.keyButton.getX() - 6, top + 2, this.keyButton.getX() - 3, top + 18, 0xFFE0533D);
                }
            }

            @Override
            public List<? extends GuiEventListener> children() {
                return ImmutableList.of(this.keyButton, this.resetButton);
            }

            @Override
            public List<? extends NarratableEntry> narratables() {
                return ImmutableList.of(this.keyButton, this.resetButton);
            }
        }
    }
}
