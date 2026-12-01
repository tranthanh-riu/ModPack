package com.eldenringcore.mechanic;

import com.eldenringcore.registry.ModWorldgen;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * /eldenstory command for Storyline Progression, Fast Travel & Map Generation:
 * - /eldenstory status             : Show current Elden Ring Chapter, Great Runes & next objective
 * - /eldenstory graces             : Open clickable Site of Grace Fast Travel menu
 * - /eldenstory tp <index>         : Fast travel to discovered Site of Grace #index
 * - /eldenstory build_limgrave     : Build Chapter 1-2 route (Limgrave -> Stormveil -> Erdtree)
 * - /eldenstory build_all_chapters : Build all 7 Chapters & all 13 Boss Arenas + Fast Travel Graces!
 * - /eldenstory build_catacomb     : Build an underground Elden Ring Catacomb with Smithing Stone loot
 * - /eldenstory reset              : Reset story progression to Chapter 1
 */
public class EldenStoryCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("eldenstory")
                .then(Commands.literal("status").executes(ctx -> {
                    ServerLevel level = ctx.getSource().getLevel();
                    StoryProgressionManager story = StoryProgressionManager.get(level);
                    int ch = story.getCurrentChapter();
                    ctx.getSource().sendSuccess(() -> Component.literal("=== ELDEN RING STORYLINE ===").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
                    ctx.getSource().sendSuccess(() -> story.chapterTitle(ch).copy().withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD), false);
                    ctx.getSource().sendSuccess(() -> Component.literal("Great Runes: " + story.getGreatRuneCount() + " / 7").withStyle(ChatFormatting.GOLD), false);
                    ctx.getSource().sendSuccess(() -> Component.translatable("story.eldenring_core.objective_line", story.currentObjective()).withStyle(ChatFormatting.WHITE), false);
                    return 1;
                }))
                .then(Commands.literal("enter_world").executes(ctx -> {
                    if (ctx.getSource().getEntity() instanceof ServerPlayer player) {
                        if (!LandsBetweenEntry.enter(player)) {
                            ctx.getSource().sendFailure(Component.translatable("message.eldenring_core.no_lands_between"));
                            return 0;
                        }
                        ServerLevel lb = player.server.getLevel(ModWorldgen.LANDS_BETWEEN_LEVEL);
                        GraceFastTravelManager.get(lb).sendFastTravelMenu(player);
                    }
                    return 1;
                }))
                .then(Commands.literal("graces").executes(ctx -> {
                    if (ctx.getSource().getEntity() instanceof ServerPlayer player) {
                        GraceFastTravelManager.get(ctx.getSource().getLevel()).sendFastTravelMenu(player);
                    }
                    return 1;
                }))
                .then(Commands.literal("tp")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1)).executes(ctx -> {
                            if (ctx.getSource().getEntity() instanceof ServerPlayer player) {
                                int idx = IntegerArgumentType.getInteger(ctx, "index");
                                if (!GraceFastTravelManager.get(ctx.getSource().getLevel()).teleportPlayer(player, idx)) {
                                    ctx.getSource().sendFailure(Component.translatable("message.eldenring_core.grace.not_found", idx));
                                }
                            }
                            return 1;
                        })))
                .then(Commands.literal("build_limgrave").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    ServerLevel level = ctx.getSource().getLevel();
                    BlockPos origin = BlockPos.containing(ctx.getSource().getPosition());
                    LandsBetweenBuilder.buildLimgraveToStormveilRoute(level, origin);
                    ctx.getSource().sendSuccess(() -> Component.translatable("message.eldenring_core.built_limgrave").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
                    return 1;
                }))
                .then(Commands.literal("build_all_chapters").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    ServerLevel level = ctx.getSource().getLevel();
                    BlockPos origin = BlockPos.containing(ctx.getSource().getPosition());
                    LandsBetweenBuilder.buildAllSevenChapters(level, origin);
                    ctx.getSource().sendSuccess(() -> Component.translatable("message.eldenring_core.built_all").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                    return 1;
                }))
                .then(Commands.literal("build_catacomb").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    ServerLevel level = ctx.getSource().getLevel();
                    BlockPos origin = BlockPos.containing(ctx.getSource().getPosition());
                    LandsBetweenBuilder.buildCatacomb(level, origin);
                    ctx.getSource().sendSuccess(() -> Component.translatable("message.eldenring_core.built_catacomb").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
                    return 1;
                }))
                .then(Commands.literal("reset").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    StoryProgressionManager.get(ctx.getSource().getLevel()).reset();
                    ctx.getSource().sendSuccess(() -> Component.translatable("message.eldenring_core.story_reset").withStyle(ChatFormatting.YELLOW), true);
                    return 1;
                }))
        );
    }
}
