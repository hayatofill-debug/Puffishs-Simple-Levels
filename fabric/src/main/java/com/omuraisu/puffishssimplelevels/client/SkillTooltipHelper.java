package com.omuraisu.puffishssimplelevels.client;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.puffish.skillsmod.client.data.ClientCategoryData;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SkillTooltipHelper {

    public record ActiveSkill(String categoryId, String skillId) {
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<ActiveSkill> CURRENT_CONTEXT = new ThreadLocal<>();

    private SkillTooltipHelper() {
    }

    public static void setContext(String categoryId, String skillId) {
        if (categoryId == null || skillId == null) {
            CURRENT_CONTEXT.remove();
            return;
        }
        CURRENT_CONTEXT.set(new ActiveSkill(categoryId, skillId));
    }

    public static ActiveSkill currentContext() {
        return CURRENT_CONTEXT.get();
    }

    public static void clearContext() {
        CURRENT_CONTEXT.remove();
    }

    public static void recordHoveredSkill(String categoryId, String skillId) {
        if (categoryId == null || skillId == null || skillId.isBlank()) {
            return;
        }
        ClientLevelSyncCache.setLastHoveredSkill(categoryId, skillId);
    }

    public static List<FormattedCharSequence> appendLevelTooltip(
            Screen screen,
            List<FormattedCharSequence> originalTooltip
    ) {
        if (screen == null || originalTooltip == null || originalTooltip.isEmpty()) {
            return originalTooltip;
        }
        ClientCategoryData activeCategory = readActiveCategory(screen);
        if (activeCategory == null
                || activeCategory.getConfig() == null
                || activeCategory.getConfig().id() == null) {
            return originalTooltip;
        }

        String categoryId = activeCategory.getConfig().id().toString();
        String hoveredSkillId = ClientLevelSyncCache.getLastHoveredSkillId(categoryId);
        if (hoveredSkillId == null) {
            return originalTooltip;
        }

        ClientLevelSyncCache.CategorySyncSnapshot snapshot = ClientLevelSyncCache.findCategory(categoryId);
        if (snapshot == null) {
            return originalTooltip;
        }

        ClientLevelSyncCache.SkillSyncEntry entry = snapshot.skills().get(hoveredSkillId);
        if (entry == null) {
            LOGGER.debug(
                    "[SL] tooltip miss cat={} hovered={} cacheKeys={}",
                    categoryId,
                    hoveredSkillId,
                    snapshot.skills().keySet()
            );
            return originalTooltip;
        }

        boolean infinite = entry.maxLevel() <= 0 || entry.maxLevel() == Integer.MAX_VALUE;
        if (!entry.repeatable() && !infinite && entry.maxLevel() <= 1) {
            return originalTooltip;
        }

        List<FormattedCharSequence> copy = new ArrayList<>(originalTooltip);
        Component levelLine = entry.repeatable()
                ? LevelDisplayFormatter.formatTooltipUses(entry.level())
                : LevelDisplayFormatter.formatTooltipLevel(
                        entry.level(),
                        entry.maxLevel(),
                        false,
                        infinite
                );
        copy.add(Math.min(1, copy.size()), levelLine.getVisualOrderText());

        if (Minecraft.getInstance().options.advancedItemTooltips && entry.level() >= 1_000) {
            copy.add(
                    Math.min(2, copy.size()),
                    Component.literal("Raw: " + entry.level() + "/" + entry.maxLevel())
                            .withStyle(style -> style.withColor(0x666666))
                            .getVisualOrderText()
            );
        }
        return copy;
    }

    private static ClientCategoryData readActiveCategory(Screen screen) {
        try {
            Field f = screen.getClass().getDeclaredField("optActiveCategoryData");
            f.setAccessible(true);
            Object val = f.get(screen);
            if (val instanceof Optional<?> opt
                    && opt.isPresent()
                    && opt.get() instanceof ClientCategoryData data) {
                return data;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return null;
    }
}