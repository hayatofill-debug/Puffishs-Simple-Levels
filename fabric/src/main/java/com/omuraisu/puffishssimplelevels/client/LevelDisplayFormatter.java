package com.omuraisu.puffishssimplelevels.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

public final class LevelDisplayFormatter {

    private LevelDisplayFormatter() {}

    /**
     * ホバー時ツールチップ（スキル名の下）用の表示を生成する。
     */
    public static MutableComponent formatTooltipUses(int draws) {
        int safeDraws = Math.max(0, draws);
        return Component.literal("Uses ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(formatNumberJoke(safeDraws)).withStyle(colorForX(safeDraws)))
                .append(Component.literal("/").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("∞").withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    public static MutableComponent formatTooltipLevel(
            int level,
            int maxLevel,
            boolean singleUse,
            boolean infinite
    ) {
        if (singleUse || (!infinite && maxLevel <= 1)) {
            return Component.literal("Level ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("1/1").withStyle(ChatFormatting.DARK_GRAY));
        }

        int safeLevel = Math.max(0, level);
        ChatFormatting xColor = colorForX(safeLevel);

        if (infinite) {
            return Component.literal("Level ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(formatNumberJoke(safeLevel)).withStyle(xColor))
                    .append(Component.literal("/").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("∞").withStyle(ChatFormatting.LIGHT_PURPLE));
        }

        int safeMax = Math.max(safeLevel, maxLevel);
        if (safeLevel >= safeMax) {
            return Component.literal("Level ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("MAX")
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        }

        ChatFormatting yColor = colorForY(safeMax);
        return Component.literal("Level ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(formatNumberJoke(safeLevel)).withStyle(xColor))
                .append(Component.literal("/").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal(formatNumberJoke(safeMax)).withStyle(yColor));
    }

    // 0/1 は単発扱い、2-10 が最小帯、以降は 10 間隔で色を変更
    public static ChatFormatting colorForX(int level) {
        if (level <= 1) {
            return ChatFormatting.GRAY;
        }
        int step = (level - 2) / 10;
        return switch (Math.floorMod(step, 6)) {
            case 0 -> ChatFormatting.GREEN;
            case 1 -> ChatFormatting.AQUA;
            case 2 -> ChatFormatting.YELLOW;
            case 3 -> ChatFormatting.GOLD;
            case 4 -> ChatFormatting.LIGHT_PURPLE;
            default -> ChatFormatting.RED;
        };
    }

    public static ChatFormatting colorForY(int maxLevel) {
        if (maxLevel == Integer.MAX_VALUE) {
            return ChatFormatting.LIGHT_PURPLE;
        }
        if (maxLevel <= 10) {
            return ChatFormatting.WHITE;
        }
        if (maxLevel <= 50) {
            return ChatFormatting.AQUA;
        }
        if (maxLevel <= 100) {
            return ChatFormatting.GOLD;
        }
        return ChatFormatting.RED;
    }

    public static String formatNumberJoke(int value) {
        if (value == Integer.MAX_VALUE) {
            return "2^31-1";
        }
        if (value >= 1_000_000_000) {
            return String.format(Locale.ROOT, "10^%.1f", Math.log10(value));
        }
        if (value >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1e", (double) value);
        }
        if (value >= 1_000) {
            return (value / 1000) + "K";
        }
        return Integer.toString(value);
    }
}