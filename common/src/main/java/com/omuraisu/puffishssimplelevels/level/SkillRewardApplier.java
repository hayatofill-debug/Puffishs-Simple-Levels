package com.omuraisu.puffishssimplelevels.level;

import com.omuraisu.puffishssimplelevels.Constants;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public final class SkillRewardApplier {

    private SkillRewardApplier() {}

    public static void syncRewards(
            ServerPlayer player,
            String categoryId,
            String skillId,
            int level,
            List<SkillMetadataRegistry.RewardEntry> rewards
    ) {
        if (player == null || categoryId == null || skillId == null || rewards == null || rewards.isEmpty()) {
            return;
        }

        int safeLevel = Math.max(0, level);
        String safeCategory = sanitizePath(categoryId);
        String safeSkill = sanitizePath(skillId);

        Map<String, EnumMap<SkillMetadataRegistry.RewardOp, Double>> aggregated =
                aggregateRewards(safeLevel, rewards);

        for (Map.Entry<String, EnumMap<SkillMetadataRegistry.RewardOp, Double>> attrEntry : aggregated.entrySet()) {
            Holder<Attribute> attrHolder = resolveAttribute(attrEntry.getKey());
            if (attrHolder == null) {
                Constants.LOG.warn("[SL] Unknown attribute '{}' in skill rewards", attrEntry.getKey());
                continue;
            }

            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) {
                continue;
            }

            String attrKey = sanitizePath(attrEntry.getKey());
            EnumMap<SkillMetadataRegistry.RewardOp, Double> ops = attrEntry.getValue();

            applyOrRemove(
                    instance,
                    ResourceLocation.fromNamespaceAndPath(
                            Constants.MOD_ID,
                            safeCategory + "/" + attrKey + "_add"
                    ),
                    ops.getOrDefault(SkillMetadataRegistry.RewardOp.ADDITION, 0.0),
                    AttributeModifier.Operation.ADD_VALUE
            );

            applyOrRemove(
                    instance,
                    ResourceLocation.fromNamespaceAndPath(
                            Constants.MOD_ID,
                            safeCategory + "/" + attrKey + "_mul_base"
                    ),
                    ops.getOrDefault(SkillMetadataRegistry.RewardOp.MULTIPLY_BASE, 0.0),
                    AttributeModifier.Operation.ADD_MULTIPLIED_BASE
            );

            applyOrRemove(
                    instance,
                    ResourceLocation.fromNamespaceAndPath(
                            Constants.MOD_ID,
                            safeCategory + "/" + safeSkill + "_" + attrKey + "_mul_total"
                    ),
                    ops.getOrDefault(SkillMetadataRegistry.RewardOp.MULTIPLY_TOTAL, 0.0),
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            );
        }
    }

    private static Map<String, EnumMap<SkillMetadataRegistry.RewardOp, Double>> aggregateRewards(
            int safeLevel,
            List<SkillMetadataRegistry.RewardEntry> rewards
    ) {
        Map<String, EnumMap<SkillMetadataRegistry.RewardOp, Double>> aggregated = new HashMap<>();

        for (SkillMetadataRegistry.RewardEntry entry : rewards) {
            if (entry == null || entry.attribute() == null || entry.attribute().isBlank()) {
                continue;
            }
            EnumMap<SkillMetadataRegistry.RewardOp, Double> ops = aggregated.computeIfAbsent(
                    entry.attribute(),
                    k -> new EnumMap<>(SkillMetadataRegistry.RewardOp.class)
            );

            SkillMetadataRegistry.RewardOp op = entry.operation();
            double current = ops.getOrDefault(op, 0.0);

            if (op == SkillMetadataRegistry.RewardOp.MULTIPLY_TOTAL) {
                double factor = Math.pow(1.0 + entry.value(), safeLevel) - 1.0;
                ops.put(op, current + factor);
            } else {
                ops.put(op, current + entry.value() * safeLevel);
            }
        }
        return aggregated;
    }

    private static void applyOrRemove(
            AttributeInstance instance,
            ResourceLocation id,
            double amount,
            AttributeModifier.Operation operation
    ) {
        instance.removeModifier(id);
        if (Math.abs(amount) < 1.0e-9 || !Double.isFinite(amount)) {
            return;
        }
        instance.addPermanentModifier(new AttributeModifier(id, amount, operation));
    }

    private static Holder<Attribute> resolveAttribute(String rawName) {
        ResourceLocation loc = ResourceLocation.tryParse(rawName);
        if (loc == null) {
            return null;
        }
        return BuiltInRegistries.ATTRIBUTE.get(loc)
                .<Holder<Attribute>>map(holder -> holder)
                .orElse(null);
    }

    public static String sanitizePath(String raw) {
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
    }

    public static void clearCategoryRewards(ServerPlayer player, String categoryId) {
        if (player == null) {
            return;
        }

        String ownedNamespace = Constants.MOD_ID;
        boolean hasCategory = categoryId != null && !categoryId.isBlank();
        String categoryPrefix = hasCategory ? sanitizePath(categoryId) + "/" : null;

        BuiltInRegistries.ATTRIBUTE.stream().forEach(attribute -> {
            Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
            AttributeInstance instance = player.getAttribute(holder);
            if (instance == null) {
                return;
            }

            List<ResourceLocation> toRemove = instance.getModifiers().stream()
                    .map(AttributeModifier::id)
                    .filter(id -> id.getNamespace().equals(ownedNamespace))
                    .filter(id -> !hasCategory || id.getPath().startsWith(categoryPrefix))
                    .toList();

            for (ResourceLocation id : toRemove) {
                instance.removeModifier(id);
            }
        });

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }
}