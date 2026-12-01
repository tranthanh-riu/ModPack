package com.eldenringcore.mechanic;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;

/**
 * Authentic 7-Chapter Elden Ring Storyline & Great Rune Progression Tracker (persisted per world).
 * Route mirrors the original game:
 * Ch1 Limgrave (Margit) -> Ch2 Stormveil (Godrick) -> Ch3 Liurnia & Caelid (2 Great Runes to unseal Leyndell)
 * -> Ch4 Leyndell Royal Capital (Morgott) -> Ch5 Mountaintops (Fire Giant & Burn Erdtree)
 * -> Ch6 Crumbling Farum Azula (Maliketh + optional Haligtree Malenia) -> Ch7 Ashen Capital (Godfrey -> Radagon/Elden Beast).
 */
public class StoryProgressionManager extends SavedData {
    private static final String DATA_NAME = "eldenring_core_story";
    private static final Set<String> GREAT_RUNE_BEARERS = Set.of(
            "godrick", "rennala", "radahn", "morgott", "rykard", "mohg", "malenia"
    );

    private final Set<String> defeatedBosses = new HashSet<>();

    public static StoryProgressionManager get(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(
                StoryProgressionManager::load,
                StoryProgressionManager::new,
                DATA_NAME
        );
    }

    public static StoryProgressionManager load(CompoundTag tag) {
        StoryProgressionManager mgr = new StoryProgressionManager();
        ListTag list = tag.getList("DefeatedBosses", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            mgr.defeatedBosses.add(list.getString(i));
        }
        return mgr;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String id : this.defeatedBosses) {
            list.add(StringTag.valueOf(id));
        }
        tag.put("DefeatedBosses", list);
        return tag;
    }

    public void reset() {
        this.defeatedBosses.clear();
        this.setDirty();
    }

    public boolean isDefeated(String bossId) {
        return this.defeatedBosses.contains(bossId);
    }

    public int getGreatRuneCount() {
        int count = 0;
        for (String bearer : GREAT_RUNE_BEARERS) {
            if (this.defeatedBosses.contains(bearer)) count++;
        }
        return count;
    }

    public int getCurrentChapter() {
        if (isDefeated("radagon")) return 8; // Elden Lord!
        if (isDefeated("maliketh")) return 7; // Ashen Capital -> Godfrey -> Radagon/Elden Beast
        if (isDefeated("fire_giant")) return 6; // Crumbling Farum Azula -> Maliketh
        if (isDefeated("morgott")) return 5; // Mountaintops -> Fire Giant
        if (getGreatRuneCount() >= 2) return 4; // Leyndell Seal Broken -> Morgott
        if (isDefeated("godrick")) return 3; // Liurnia & Caelid -> Collect 2nd Great Rune
        if (isDefeated("margit")) return 2; // Stormveil Castle -> Godrick
        return 1; // Limgrave -> Stormveil Bridge (Margit)
    }

    /** Chapter title (story.eldenring_core.chapter.1..7, 8 = the end). */
    public Component chapterTitle(int ch) {
        return Component.translatable("story.eldenring_core.chapter." + Math.max(1, Math.min(ch, 8)));
    }

    /** Current objective (story.eldenring_core.objective.N; chapter 3 shows the Great Rune count). */
    public Component currentObjective() {
        int ch = Math.max(1, Math.min(getCurrentChapter(), 8));
        return ch == 3
                ? Component.translatable("story.eldenring_core.objective.3", getGreatRuneCount())
                : Component.translatable("story.eldenring_core.objective." + ch);
    }

    public void recordBossDefeated(ServerLevel level, String bossId) {
        int prevChapter = getCurrentChapter();
        boolean newlyDefeated = this.defeatedBosses.add(bossId);
        if (!newlyDefeated) return;
        this.setDirty();

        int newChapter = getCurrentChapter();
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (GREAT_RUNE_BEARERS.contains(bossId)) {
                p.sendSystemMessage(Component.translatable("story.eldenring_core.great_rune", bossId.toUpperCase(), getGreatRuneCount()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            }
            if (newChapter > prevChapter) {
                p.sendSystemMessage(Component.literal("=========================================").withStyle(ChatFormatting.YELLOW));
                p.sendSystemMessage(chapterTitle(newChapter).copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                p.sendSystemMessage(Component.translatable("story.eldenring_core.objective_line", currentObjective()).withStyle(ChatFormatting.WHITE));
                p.sendSystemMessage(Component.literal("=========================================").withStyle(ChatFormatting.YELLOW));
            }
        }
    }
}
