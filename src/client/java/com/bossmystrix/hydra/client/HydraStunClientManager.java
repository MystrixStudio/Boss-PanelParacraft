package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.network.HydraStunMashPayload;
import com.bossmystrix.hydra.network.HydraStunStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * Client presentation/input side of the R34 shockwave stun.
 *
 * <p>The server remains authoritative. This class only reports discrete SPACE down-edges, suppresses
 * local movement input to avoid prediction jitter, and draws a normalized HUD prompt. All HUD
 * coordinates are derived from guiWidth/guiHeight ratios, so changing GUI scale or window resolution
 * keeps the prompt at the same relative screen position.</p>
 */
public final class HydraStunClientManager {
    private static final ResourceLocation BASE_PROMPT =
        HydraBootstrap.id("textures/gui/stun_key_base.png");
    private static final ResourceLocation SPACE_PROMPT =
        HydraBootstrap.id("textures/gui/stun_key_space.png");
    private static final int TEXTURE_WIDTH = 329;
    private static final int TEXTURE_HEIGHT = 98;

    // Normalized placement: horizontally centered, lower-middle like the supplied reference.
    private static final float HUD_CENTER_X = 0.50f;
    private static final float HUD_CENTER_Y = 0.675f;
    private static final float HUD_WIDTH_RATIO = 0.140f;

    private static boolean active;
    private static int presses;
    private static int requiredPresses = 15;
    private static boolean spaceWasDown;

    public static void applyState(HydraStunStatePayload payload) {
        if (payload == null) return;
        boolean wasActive = active;
        active = payload.active();
        presses = Mth.clamp(payload.presses(), 0, Math.max(1, payload.requiredPresses()));
        requiredPresses = Math.max(1, payload.requiredPresses());
        if (!wasActive && active) {
            spaceWasDown = isPhysicalSpaceDown(Minecraft.getInstance());
            HydraPostFxManager.triggerStun();
        } else if (wasActive && !active) {
            spaceWasDown = false;
            HydraPostFxManager.clearStun();
        }
    }

    public static void tick(Minecraft minecraft) {
        if (!active || minecraft.player == null || minecraft.level == null) {
            spaceWasDown = false;
            return;
        }

        boolean spaceDown = isPhysicalSpaceDown(minecraft);
        if (spaceDown && !spaceWasDown) {
            // Optimistic UI feedback; the next S2C state remains authoritative and corrects it.
            presses = Math.min(requiredPresses, presses + 1);
            ClientPlayNetworking.send(HydraStunMashPayload.INSTANCE);
        }
        spaceWasDown = spaceDown;

        // Local prediction suppression. Server-side X/Z pinning in HydraStunManager is the
        // authoritative lock; zeroing Input here simply prevents visible rubber-banding.
        var input = minecraft.player.input;
        input.leftImpulse = 0.0f;
        input.forwardImpulse = 0.0f;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
        var motion = minecraft.player.getDeltaMovement();
        minecraft.player.setDeltaMovement(0.0, motion.y, 0.0);
        minecraft.player.setSprinting(false);
    }

    public static void renderHud(GuiGraphics graphics) {
        if (!active) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;

        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();

        // Width is a percentage of the current scaled canvas. Because the canvas itself inversely
        // follows GUI scale, the final physical size/position stays resolution- and GUI-scale-stable.
        int width = Math.max(1, Math.round(guiWidth * HUD_WIDTH_RATIO));
        int height = Math.max(1, Math.round(width * (TEXTURE_HEIGHT / (float)TEXTURE_WIDTH)));
        int centerX = Math.round(guiWidth * HUD_CENTER_X);
        int centerY = Math.round(guiHeight * HUD_CENTER_Y);
        int x = centerX - width / 2;
        int y = centerY - height / 2;

        // The two user-supplied sprites form a real key state: neutral while waiting and the
        // red-wing SPACE version while the physical key is currently held. This gives immediate
        // feedback without moving/scaling the prompt itself.
        ResourceLocation promptTexture = isPhysicalSpaceDown(minecraft) ? SPACE_PROMPT : BASE_PROMPT;
        graphics.blit(promptTexture, x, y, width, height,
            0.0f, 0.0f, TEXTURE_WIDTH, TEXTURE_HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);

        float progress = Mth.clamp(presses / (float)requiredPresses, 0.0f, 1.0f);
        int keyLeft = x + Math.round(width * 0.175f);
        int keyRight = x + Math.round(width * 0.825f);
        int keyTop = y + Math.round(height * 0.25f);
        int keyBottom = y + Math.round(height * 0.61f);
        int keyWidth = Math.max(1, keyRight - keyLeft);

        // Purple progress fill is kept inside the white key face and intentionally translucent so
        // the supplied sprite remains visible beneath it.
        int fillWidth = Math.round(keyWidth * progress);
        if (fillWidth > 0) {
            graphics.fill(keyLeft, keyBottom - 2, keyLeft + fillWidth, keyBottom, 0xFF9C42FF);
        }

        Component keyLabel = Component.translatable("hud.bossmystrix.stun.space");
        Component counter = Component.literal(presses + " / " + requiredPresses);
        int labelY = keyTop + Math.max(0, (keyBottom - keyTop - 8) / 2);
        graphics.drawCenteredString(minecraft.font, keyLabel, centerX, labelY, 0xFF2B2030);
        graphics.drawCenteredString(minecraft.font, counter, centerX,
            y + Math.round(height * 0.72f), 0xFFFFFFFF);
    }

    private static boolean isPhysicalSpaceDown(Minecraft minecraft) {
        if (minecraft == null || minecraft.getWindow() == null) return false;
        long window = minecraft.getWindow().getWindow();
        return window != 0L && GLFW.glfwGetKey(window, GLFW.GLFW_KEY_SPACE) == GLFW.GLFW_PRESS;
    }

    public static boolean isActive() {
        return active;
    }

    private HydraStunClientManager() {}
}
