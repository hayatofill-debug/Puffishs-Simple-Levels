package com.omuraisu.puffishssimplelevels.mixin.client;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import com.omuraisu.puffishssimplelevels.client.SkillTooltipHelper;
import net.minecraft.client.Minecraft;
import net.puffish.skillsmod.client.config.skill.ClientSkillConfig;
import net.puffish.skillsmod.client.config.skill.ClientSkillDefinitionConfig;
import net.puffish.skillsmod.client.data.ClientCategoryData;
import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;

@Mixin(targets = "net.puffish.skillsmod.client.gui.SkillsScreen")
public abstract class MixinSkillsScreenHover {

    @Unique
    private static volatile boolean sl$methodsResolved = false;
    @Unique
    private static volatile boolean sl$loggedHoverReflectError = false;

    @Unique
    private static volatile Field sl$optActiveCategoryDataField;
    @Unique
    private static volatile Method sl$getMousePos;
    @Unique
    private static volatile Method sl$isInsideContent;
    @Unique
    private static volatile Method sl$getTransformedMouse;
    @Unique
    private static volatile Method sl$isInsideSkill;

    @Unique
    private static String sl$lastLoggedKey;

    @Inject(method = "render", at = @At("HEAD"), remap = false, require = 0)
    private void sl$clearOnRenderHead(CallbackInfo ci) {
        SkillTooltipHelper.clearContext();
    }

    @Inject(method = "drawContentWithCategory", at = @At("HEAD"), remap = false, require = 0)
    private void sl$setContextBeforeDraw(CallbackInfo ci) {
        ClientCategoryData activeCategoryData = sl$readActiveCategory(this);
        if (activeCategoryData == null
                || activeCategoryData.getConfig() == null
                || activeCategoryData.getConfig().id() == null) {
            SkillTooltipHelper.clearContext();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        if (scale <= 0.0) {
            SkillTooltipHelper.clearContext();
            return;
        }
        double mouseX = mc.mouseHandler.xpos() / scale;
        double mouseY = mc.mouseHandler.ypos() / scale;

        String categoryId = activeCategoryData.getConfig().id().toString();
        ClientSkillConfig hoveredSkill = sl$findHoveredSkill(this, mouseX, mouseY, activeCategoryData);
        if (hoveredSkill != null) {
            SkillTooltipHelper.setContext(categoryId, hoveredSkill.id());
        } else {
            SkillTooltipHelper.clearContext();
        }
    }

    @Inject(method = "drawContentWithCategory", at = @At("RETURN"), remap = false, require = 0)
    private void sl$recordHoveredSkillOnRender(CallbackInfo ci) {
        try {
            ClientCategoryData activeCategoryData = sl$readActiveCategory(this);
            if (activeCategoryData == null
                    || activeCategoryData.getConfig() == null
                    || activeCategoryData.getConfig().id() == null) {
                return;
            }

            Minecraft mc = Minecraft.getInstance();
            double scale = mc.getWindow().getGuiScale();
            if (scale <= 0.0) {
                return;
            }
            double mouseX = mc.mouseHandler.xpos() / scale;
            double mouseY = mc.mouseHandler.ypos() / scale;

            String categoryId = activeCategoryData.getConfig().id().toString();
            ClientSkillConfig hoveredSkill = sl$findHoveredSkill(this, mouseX, mouseY, activeCategoryData);
            String skillId = hoveredSkill != null ? hoveredSkill.id() : null;

            if (skillId != null) {
                SkillTooltipHelper.recordHoveredSkill(categoryId, skillId);
            } else {
                ClientLevelSyncCache.setLastHoveredSkill(categoryId, null);
            }

            String logKey = categoryId + "#" + skillId;
            if (skillId != null && !logKey.equals(sl$lastLoggedKey)) {
                sl$lastLoggedKey = logKey;
                Constants.LOG.debug(
                        "[SL] hover changed cat={} skill={} def={}",
                        categoryId,
                        skillId,
                        hoveredSkill.definitionId()
                );
            } else if (skillId == null) {
                sl$lastLoggedKey = null;
            }
        } finally {
            SkillTooltipHelper.clearContext();
        }
    }

    @Unique
    private static void sl$ensureReflectionCached(Class<?> screenClass) {
        if (sl$methodsResolved) {
            return;
        }
        synchronized (MixinSkillsScreenHover.class) {
            if (sl$methodsResolved) {
                return;
            }
            try {
                Field f = screenClass.getDeclaredField("optActiveCategoryData");
                f.setAccessible(true);
                sl$optActiveCategoryDataField = f;

                Method getMousePos = screenClass.getDeclaredMethod("getMousePos", double.class, double.class);
                Method isInsideContent = screenClass.getDeclaredMethod("isInsideContent", Vector2i.class);
                Method getTransformedMouse = screenClass.getDeclaredMethod(
                        "getTransformedMousePos",
                        double.class,
                        double.class,
                        ClientCategoryData.class
                );
                Method isInsideSkill = screenClass.getDeclaredMethod(
                        "isInsideSkill",
                        Vector2i.class,
                        ClientSkillConfig.class,
                        ClientSkillDefinitionConfig.class
                );

                getMousePos.setAccessible(true);
                isInsideContent.setAccessible(true);
                getTransformedMouse.setAccessible(true);
                isInsideSkill.setAccessible(true);

                sl$getMousePos = getMousePos;
                sl$isInsideContent = isInsideContent;
                sl$getTransformedMouse = getTransformedMouse;
                sl$isInsideSkill = isInsideSkill;
            } catch (ReflectiveOperationException e) {
                if (!sl$loggedHoverReflectError) {
                    sl$loggedHoverReflectError = true;
                    Constants.LOG.warn("[SL] hover reflection cache failed", e);
                }
            } finally {
                sl$methodsResolved = true;
            }
        }
    }

    @Unique
    private static ClientCategoryData sl$readActiveCategory(Object screen) {
        sl$ensureReflectionCached(screen.getClass());
        Field f = sl$optActiveCategoryDataField;
        if (f == null) {
            return null;
        }
        try {
            Object val = f.get(screen);
            if (val instanceof Optional<?> opt
                    && opt.isPresent()
                    && opt.get() instanceof ClientCategoryData data) {
                return data;
            }
        } catch (ReflectiveOperationException e) {
            if (!sl$loggedHoverReflectError) {
                sl$loggedHoverReflectError = true;
                Constants.LOG.warn("[SL] readActiveCategory failed", e);
            }
        }
        return null;
    }

    @Unique
    private static ClientSkillConfig sl$findHoveredSkill(
            Object screen,
            double mouseX,
            double mouseY,
            ClientCategoryData activeCategoryData
    ) {
        sl$ensureReflectionCached(screen.getClass());
        Method getMousePos = sl$getMousePos;
        Method isInsideContent = sl$isInsideContent;
        Method getTransformedMouse = sl$getTransformedMouse;
        Method isInsideSkill = sl$isInsideSkill;
        if (getMousePos == null || isInsideContent == null || getTransformedMouse == null || isInsideSkill == null) {
            return null;
        }

        try {
            Vector2i mouse = (Vector2i) getMousePos.invoke(screen, mouseX, mouseY);
            if (!Boolean.TRUE.equals(isInsideContent.invoke(screen, mouse))) {
                return null;
            }

            Vector2i transformed = (Vector2i) getTransformedMouse.invoke(
                    screen,
                    mouseX,
                    mouseY,
                    activeCategoryData
            );
            var category = activeCategoryData.getConfig();
            for (ClientSkillConfig skill : category.skills().values()) {
                ClientSkillDefinitionConfig def = category.definitions().get(skill.definitionId());
                if (def != null && Boolean.TRUE.equals(isInsideSkill.invoke(screen, transformed, skill, def))) {
                    return skill;
                }
            }
        } catch (ReflectiveOperationException e) {
            if (!sl$loggedHoverReflectError) {
                sl$loggedHoverReflectError = true;
                Constants.LOG.warn("[SL] findHoveredSkill reflection failed", e);
            }
        }
        return null;
    }
}