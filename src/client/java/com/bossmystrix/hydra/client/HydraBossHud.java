package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Client-side replacement for Hydra's vanilla boss bar.
 *
 * <p>The server no longer exposes a {@code ServerBossEvent} for Hydra. The HUD reads the
 * tracked Hydra entity directly, so health/max-health remain authoritative and synchronized
 * through vanilla LivingEntity/attribute data without an extra per-hit network packet.</p>
 */
public final class HydraBossHud {
    private static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath(
        "bossmystrix", "textures/gui/hydra_bossbar_frame.png");
    private static final ResourceLocation FILL = ResourceLocation.fromNamespaceAndPath(
        "bossmystrix", "textures/gui/hydra_bossbar_fill.png");

    // Original Hydra HUD artwork rendered as ONE immutable composition.
    // Never resize/rebuild the portrait and bar separately: doing so creates a visible seam at the join.
    // Only the transparent canvas margins were cropped from the supplied source artwork.
    private static final int FRAME_TEXTURE_WIDTH = 1912;
    private static final int FRAME_TEXTURE_HEIGHT = 475;
    private static final int FILL_TEXTURE_WIDTH = 1024;
    private static final int FILL_TEXTURE_HEIGHT = 64;

    // Reference layout: compact, anchored to the upper-left instead of centered like vanilla.
    private static final float HUD_WIDTH_RATIO = 0.40f;
    private static final float HUD_MARGIN_X_RATIO = 0.010f;
    private static final float HUD_MARGIN_Y_RATIO = 0.012f;

    // Exact inner opening of the original decorative frame (source-pixel coordinates converted to ratios).
    // This keeps the health fill away from the portrait and prevents cyan from leaking under the artwork.
    private static final float FILL_X = 354.0f / FRAME_TEXTURE_WIDTH;
    private static final float FILL_Y = 166.0f / FRAME_TEXTURE_HEIGHT;
    private static final float FILL_WIDTH = 1454.0f / FRAME_TEXTURE_WIDTH;
    private static final float FILL_HEIGHT = 92.0f / FRAME_TEXTURE_HEIGHT;

    private static int displayedHydraId = Integer.MIN_VALUE;
    private static float displayedProgress = 1.0f;

    public static void render(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.options.hideGui) {
            reset();
            return;
        }

        HydraEntity hydra = findHudHydra(minecraft);
        if (hydra == null) {
            reset();
            return;
        }

        float maxHealth = Math.max(1.0f, hydra.getMaxHealth());
        float targetProgress = Mth.clamp(hydra.getHealth() / maxHealth, 0.0f, 1.0f);

        if (displayedHydraId != hydra.getId()) {
            displayedHydraId = hydra.getId();
            displayedProgress = targetProgress;
        } else {
            // Small visual interpolation prevents 20 TPS health updates from looking stepped at high FPS.
            displayedProgress = Mth.lerp(0.18f, displayedProgress, targetProgress);
            if (Math.abs(displayedProgress - targetProgress) < 0.001f) {
                displayedProgress = targetProgress;
            }
        }

        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        int hudWidth = Math.max(1, Math.round(guiWidth * HUD_WIDTH_RATIO));
        int hudHeight = Math.max(1, Math.round(hudWidth * (FRAME_TEXTURE_HEIGHT / (float) FRAME_TEXTURE_WIDTH)));
        int x = Math.max(2, Math.round(guiWidth * HUD_MARGIN_X_RATIO));
        int y = Math.max(2, Math.round(guiHeight * HUD_MARGIN_Y_RATIO));

        int fillX = x + Math.round(hudWidth * FILL_X);
        int fillY = y + Math.round(hudHeight * FILL_Y);
        int fillMaxWidth = Math.max(1, Math.round(hudWidth * FILL_WIDTH));
        int fillHeight = Math.max(3, Math.round(hudHeight * FILL_HEIGHT));
        int fillWidth = Mth.clamp(Math.round(fillMaxWidth * displayedProgress), 0, fillMaxWidth);

        // Health fill first, artwork second. The frame therefore masks/overlays the cyan bar exactly
        // like a normal boss HUD while remaining fully transparent around the decorative silhouette.
        if (fillWidth > 0) {
            int sourceWidth = Math.max(1, Math.round(FILL_TEXTURE_WIDTH * displayedProgress));
            graphics.blit(FILL, fillX, fillY, fillWidth, fillHeight,
                0.0f, 0.0f, sourceWidth, FILL_TEXTURE_HEIGHT,
                FILL_TEXTURE_WIDTH, FILL_TEXTURE_HEIGHT);
        }

        graphics.blit(FRAME, x, y, hudWidth, hudHeight,
            0.0f, 0.0f, FRAME_TEXTURE_WIDTH, FRAME_TEXTURE_HEIGHT,
            FRAME_TEXTURE_WIDTH, FRAME_TEXTURE_HEIGHT);
    }

    private static HydraEntity findHudHydra(Minecraft minecraft) {
        // Match the entity's 64-chunk tracking/render range. If several Hydras exist, the nearest
        // one owns the single HUD slot so custom bars never stack over each other.
        double range = 64.0 * 16.0;
        HydraEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        for (HydraEntity hydra : minecraft.level.getEntitiesOfClass(
            HydraEntity.class,
            minecraft.player.getBoundingBox().inflate(range),
            entity -> !entity.isRemoved())) {
            double distance = hydra.distanceToSqr(minecraft.player);
            if (distance < nearestDistance) {
                nearest = hydra;
                nearestDistance = distance;
            }
        }

        return nearest;
    }

    private static void reset() {
        displayedHydraId = Integer.MIN_VALUE;
        displayedProgress = 1.0f;
    }

    private HydraBossHud() {}
}
