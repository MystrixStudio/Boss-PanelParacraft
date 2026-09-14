package com.bossmystrix.submarine.client.screen;

import com.bossmystrix.submarine.entity.SubmarineEntity;
import com.bossmystrix.submarine.network.SubmarineStorePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** Owner-only compact storage panel. The vanilla blurred/dim background is explicitly disabled. */
public final class SubmarineStorageScreen extends Screen {
    private static final int PANEL_WIDTH = 220;
    private static final int PANEL_HEIGHT = 92;
    private final int submarineId;
    private Button storeButton;

    public SubmarineStorageScreen(int submarineId) {
        super(Component.literal("SUBMARINO"));
        this.submarineId = submarineId;
    }

    private int left() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int top() {
        return (height - PANEL_HEIGHT) / 2;
    }

    @Override
    protected void init() {
        int x = left();
        int y = top();
        storeButton = Button.builder(Component.literal("GUARDAR"), button -> {
                ClientPlayNetworking.send(new SubmarineStorePayload(submarineId));
                onClose();
            })
            .bounds(x + 35, y + 51, PANEL_WIDTH - 70, 20)
            .build();
        addRenderableWidget(storeButton);
    }

    private SubmarineEntity submarine() {
        if (minecraft == null || minecraft.level == null) return null;
        Entity entity = minecraft.level.getEntity(submarineId);
        return entity instanceof SubmarineEntity submarine ? submarine : null;
    }

    @Override
    public void tick() {
        super.tick();
        SubmarineEntity submarine = submarine();
        if (storeButton != null) storeButton.active = submarine != null && !submarine.isRemoved();
        if (submarine == null || submarine.isRemoved()) onClose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally empty: no menu blur and no full-screen vanilla dim layer.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = left();
        int y = top();
        graphics.fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, 0xD0121820);
        graphics.fill(x, y, x + PANEL_WIDTH, y + 2, 0xFF48A7FF);
        graphics.drawCenteredString(font, title, width / 2, y + 10, 0xFFFFFFFF);

        SubmarineEntity submarine = submarine();
        String detail = submarine == null
            ? "Submarino no disponible"
            : "Propietario: " + submarine.getOwnerName() + "  ·  " + submarine.getSubmarineColor().displayName();
        graphics.drawCenteredString(font, Component.literal(detail), width / 2, y + 29, 0xFFD8E8F5);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
