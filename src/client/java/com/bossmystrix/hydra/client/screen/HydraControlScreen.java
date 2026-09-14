package com.bossmystrix.hydra.client.screen;

import com.bossmystrix.hydra.control.HydraControlAction;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.network.HydraControlActionPayload;
import com.bossmystrix.hydra.network.HydraControlStatPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * No-blur Hydra director console.
 *
 * <p>R42 splits the panel into COMBATE and ESTADISTICAS. Combat contains every roar/attack
 * trigger. Statistics exposes live server-authoritative editing for current/max boss health,
 * authored damage and the global health/damage/armor tuning applied to all owned summons.</p>
 */
public final class HydraControlScreen extends Screen {
    private static final int PANEL_WIDTH = 332;
    private static final int PANEL_HEIGHT = 280;
    private static final int PANEL_BOTTOM_MARGIN = 12;
    private static final int PANEL_PADDING = 5;
    private static final int GAP = 3;
    private static final int BUTTON_HEIGHT = 15;
    private static final int ROW_STEP = 17;

    private static final int TAB_Y = 29;
    private static final int ROAR_LABEL_Y = 49;
    private static final int ROAR_BUTTONS_Y = 59;
    private static final int PHYSICAL_LABEL_Y = 80;
    private static final int PHYSICAL_BUTTONS_Y = 90;
    private static final int RANGED_LABEL_Y = 145;
    private static final int RANGED_BUTTONS_Y = 155;
    private static final int SUMMON_LABEL_Y = 190;
    private static final int SUMMON_BUTTONS_Y = 200;
    private static final int CONTROL_LABEL_Y = 219;
    private static final int CONTROL_BUTTONS_Y = 229;

    private final int hydraId;
    private final List<AbstractWidget> combatWidgets = new ArrayList<>();
    private final List<AbstractWidget> statWidgets = new ArrayList<>();
    private final List<EditBox> statFields = new ArrayList<>();
    private Button combatTab;
    private Button statsTab;
    private Button aiButton;
    private Tab tab = Tab.COMBAT;

    private EditBox maxHealthField;
    private EditBox currentHealthField;
    private EditBox damageField;
    private EditBox roarImpulseField;
    private EditBox summonHealthField;
    private EditBox summonDamageField;
    private EditBox summonArmorField;

    public HydraControlScreen(int hydraId) {
        super(Component.literal("CONTROL HYDRA MYSTRIX"));
        this.hydraId = hydraId;
    }

    private int panelLeft() {
        return (this.width - Math.min(PANEL_WIDTH, this.width - 8)) / 2;
    }

    private int panelWidth() {
        return Math.min(PANEL_WIDTH, this.width - 8);
    }

    private int panelTop() {
        return Math.max(4, this.height - PANEL_HEIGHT - PANEL_BOTTOM_MARGIN);
    }

    @Override
    protected void init() {
        combatWidgets.clear();
        statWidgets.clear();
        statFields.clear();

        int width = panelWidth();
        int left = panelLeft();
        int top = panelTop();
        int contentWidth = width - PANEL_PADDING * 2;
        int columns = 4;
        int columnWidth = (contentWidth - GAP * (columns - 1)) / columns;
        int x0 = left + PANEL_PADDING;

        combatTab = addRenderableWidget(Button.builder(Component.literal("COMBATE"), b -> setTab(Tab.COMBAT))
            .bounds(x0, top + TAB_Y, 92, BUTTON_HEIGHT).build());
        statsTab = addRenderableWidget(Button.builder(Component.literal("ESTADÍSTICAS"), b -> setTab(Tab.STATS))
            .bounds(x0 + 95, top + TAB_Y, 112, BUTTON_HEIGHT).build());

        // RUGIDOS — all three are explicit operator buttons. ABISAL/INVERTIDO are panel-only in R42.
        addCombatAction(x0, top + ROAR_BUTTONS_Y, columnWidth, "CAÓTICO", HydraControlAction.ROAR);
        addCombatAction(x0 + step(columnWidth), top + ROAR_BUTTONS_Y, columnWidth, "ABISAL", HydraControlAction.ROAR_ABYSSAL);
        addCombatAction(x0 + step(columnWidth) * 2, top + ROAR_BUTTONS_Y, columnWidth, "INVERTIDO", HydraControlAction.ROAR_INVERTED);
        addCombatAction(x0 + step(columnWidth) * 3, top + ROAR_BUTTONS_Y, columnWidth, "REPULSOR", HydraControlAction.ROAR_REPULSOR);

        // ATAQUES FÍSICOS
        addCombatAction(x0, top + PHYSICAL_BUTTONS_Y, columnWidth, "SUELO", HydraControlAction.GROUND_ATTACK);
        addCombatAction(x0 + step(columnWidth), top + PHYSICAL_BUTTONS_Y, columnWidth, "ONDA", HydraControlAction.LANDING_WAVE);
        addCombatAction(x0 + step(columnWidth) * 2, top + PHYSICAL_BUTTONS_Y, columnWidth, "MORDIDA", HydraControlAction.BITE);

        addCombatAction(x0, top + PHYSICAL_BUTTONS_Y + ROW_STEP, columnWidth, "SALTO IZQ", HydraControlAction.LEAP_LEFT);
        addCombatAction(x0 + step(columnWidth), top + PHYSICAL_BUTTONS_Y + ROW_STEP, columnWidth, "SALTO DER", HydraControlAction.LEAP_RIGHT);
        addCombatAction(x0 + step(columnWidth) * 2, top + PHYSICAL_BUTTONS_Y + ROW_STEP, columnWidth, "PISOTÓN IZQ", HydraControlAction.STOMP_LEFT);
        addCombatAction(x0 + step(columnWidth) * 3, top + PHYSICAL_BUTTONS_Y + ROW_STEP, columnWidth, "PISOTÓN DER", HydraControlAction.STOMP_RIGHT);

        addCombatAction(x0, top + PHYSICAL_BUTTONS_Y + ROW_STEP * 2, columnWidth, "COLA IZQ", HydraControlAction.TAIL_LEFT);
        addCombatAction(x0 + step(columnWidth), top + PHYSICAL_BUTTONS_Y + ROW_STEP * 2, columnWidth, "COLA DER", HydraControlAction.TAIL_RIGHT);

        // ATAQUES A DISTANCIA
        addCombatAction(x0, top + RANGED_BUTTONS_Y, columnWidth, "LLUVIA ORBES", HydraControlAction.DRAGON_FIREBALL);
        addCombatAction(x0 + step(columnWidth), top + RANGED_BUTTONS_Y, columnWidth, "ABANICO VACÍO", HydraControlAction.PURPLE_FAN);
        addCombatAction(x0 + step(columnWidth) * 2, top + RANGED_BUTTONS_Y, columnWidth, "FUEGO CRUZADO", HydraControlAction.PURPLE_CROSSFIRE);
        addCombatAction(x0 + step(columnWidth) * 3, top + RANGED_BUTTONS_Y, columnWidth, "PRESIÓN", HydraControlAction.PRESSURE_COMBO);
        addCombatAction(x0, top + RANGED_BUTTONS_Y + ROW_STEP, columnWidth, "LLAMA CAB. 1", HydraControlAction.FLAME_HEAD_1);
        addCombatAction(x0 + step(columnWidth), top + RANGED_BUTTONS_Y + ROW_STEP, columnWidth, "LLAMA CAB. 4", HydraControlAction.FLAME_HEAD_4);

        // INVOCACIONES
        addCombatAction(x0, top + SUMMON_BUTTONS_Y, columnWidth, "INVOCAR", HydraControlAction.SUMMON_WAVE);
        addCombatAction(x0 + step(columnWidth), top + SUMMON_BUTTONS_Y, columnWidth, "VELAS", HydraControlAction.CANDLE_AMBUSH);
        addCombatAction(x0 + step(columnWidth) * 2, top + SUMMON_BUTTONS_Y, columnWidth, "LIMPIAR INV.", HydraControlAction.KILL_SUMMONS);

        // CONTROL
        addCombatAction(x0, top + CONTROL_BUTTONS_Y, columnWidth, "CAMBIAR TRACKER", HydraControlAction.TARGET_NEXT);
        addCombatAction(x0 + step(columnWidth), top + CONTROL_BUTTONS_Y, columnWidth, "CURAR +25", HydraControlAction.HEAL_25);
        addCombatAction(x0 + step(columnWidth) * 2, top + CONTROL_BUTTONS_Y, columnWidth, "REINICIAR", HydraControlAction.RESET_ACTIONS);
        aiButton = Button.builder(Component.literal("PAUSAR IA"), b -> sendAction(HydraControlAction.TOGGLE_AI))
            .bounds(x0 + step(columnWidth) * 3, top + CONTROL_BUTTONS_Y, columnWidth, BUTTON_HEIGHT).build();
        combatWidgets.add(aiButton);
        addRenderableWidget(aiButton);

        // ESTADÍSTICAS EN VIVO — absolute text entry + immediate -/+ buttons.
        maxHealthField = addStatRow(x0, top + 61, "VIDA MÁX HP", HydraControlStatPayload.MAX_HEALTH_HEARTS, 1000.0f);
        currentHealthField = addStatRow(x0, top + 85, "VIDA ACT HP", HydraControlStatPayload.CURRENT_HEALTH_HEARTS, 1000.0f);
        damageField = addStatRow(x0, top + 109, "DAÑO ❤", HydraControlStatPayload.BASE_DAMAGE_HEARTS, 0.5f);
        roarImpulseField = addStatRow(x0, top + 133, "IMPULSO GRITO", HydraControlStatPayload.ROAR_IMPULSE, 0.25f);
        summonHealthField = addStatRow(x0, top + 169, "SUMMON VIDA x", HydraControlStatPayload.SUMMON_HEALTH_SCALE, 0.10f);
        summonDamageField = addStatRow(x0, top + 193, "SUMMON DAÑO x", HydraControlStatPayload.SUMMON_DAMAGE_SCALE, 0.10f);
        summonArmorField = addStatRow(x0, top + 217, "SUMMON ARMOR x", HydraControlStatPayload.SUMMON_ARMOR_SCALE, 0.10f);

        addRenderableWidget(Button.builder(Component.literal("X"), b -> onClose())
            .bounds(left + width - 19, top + 3, 14, 13).build());

        setTab(tab);
        syncFieldsFromHydra(true);
    }

    private static int step(int columnWidth) {
        return columnWidth + GAP;
    }

    private void addCombatAction(int x, int y, int width, String label, HydraControlAction action) {
        Button button = Button.builder(Component.literal(label), ignored -> sendAction(action))
            .bounds(x, y, width, BUTTON_HEIGHT).build();
        combatWidgets.add(button);
        addRenderableWidget(button);
    }

    private EditBox addStatRow(int x, int y, String label, int statId, float step) {
        int labelWidth = 86;
        int minusX = x + labelWidth;
        int fieldX = minusX + 27;
        int plusX = fieldX + 74;
        int applyX = plusX + 27;

        Button minus = Button.builder(Component.literal("−"), b -> adjustStat(statId, -step))
            .bounds(minusX, y, 24, BUTTON_HEIGHT).build();
        statWidgets.add(minus);
        addRenderableWidget(minus);

        EditBox field = new EditBox(font, fieldX, y, 71, BUTTON_HEIGHT, Component.literal(label));
        field.setMaxLength(24);
        field.setFilter(value -> value.isEmpty() || value.matches("[0-9]*([.][0-9]*)?"));
        statWidgets.add(field);
        statFields.add(field);
        addRenderableWidget(field);

        Button plus = Button.builder(Component.literal("+"), b -> adjustStat(statId, step))
            .bounds(plusX, y, 24, BUTTON_HEIGHT).build();
        statWidgets.add(plus);
        addRenderableWidget(plus);

        Button apply = Button.builder(Component.literal("APLICAR"), b -> applyField(statId, field))
            .bounds(applyX, y, 58, BUTTON_HEIGHT).build();
        statWidgets.add(apply);
        addRenderableWidget(apply);

        return field;
    }

    private void setTab(Tab newTab) {
        tab = newTab;
        boolean combat = tab == Tab.COMBAT;
        for (AbstractWidget widget : combatWidgets) widget.visible = combat;
        for (AbstractWidget widget : statWidgets) widget.visible = !combat;
        if (combat) for (EditBox field : statFields) field.setFocused(false);
        if (combatTab != null) combatTab.active = !combat;
        if (statsTab != null) statsTab.active = combat;
    }

    private void sendAction(HydraControlAction action) {
        ClientPlayNetworking.send(new HydraControlActionPayload(hydraId, action.networkId()));
    }

    private void sendStat(int statId, float value) {
        // The Hydra wire protocol keeps the historical heart-based stat ids for compatibility,
        // but the operator panel exposes MAX/CURRENT health as raw HP like the dragon panel.
        float wireValue = switch (statId) {
            case HydraControlStatPayload.MAX_HEALTH_HEARTS, HydraControlStatPayload.CURRENT_HEALTH_HEARTS -> value * 0.5f;
            default -> value;
        };
        ClientPlayNetworking.send(HydraControlStatPayload.of(hydraId, statId, wireValue));
    }

    private void applyField(int statId, EditBox field) {
        try {
            sendStat(statId, Float.parseFloat(field.getValue()));
        } catch (NumberFormatException ignored) {
        }
    }

    private void adjustStat(int statId, float delta) {
        HydraEntity hydra = hydra();
        if (hydra == null) return;
        float current = statValue(hydra, statId);
        sendStat(statId, current + delta);
    }

    private float statValue(HydraEntity hydra, int statId) {
        return switch (statId) {
            case HydraControlStatPayload.MAX_HEALTH_HEARTS -> hydra.getMaxHealth();
            case HydraControlStatPayload.CURRENT_HEALTH_HEARTS -> hydra.getHealth();
            case HydraControlStatPayload.BASE_DAMAGE_HEARTS -> hydra.getBaseDamageHearts();
            case HydraControlStatPayload.ROAR_IMPULSE -> hydra.getRoarImpulse();
            case HydraControlStatPayload.SUMMON_HEALTH_SCALE -> hydra.getSummonHealthScale();
            case HydraControlStatPayload.SUMMON_DAMAGE_SCALE -> hydra.getSummonDamageScale();
            case HydraControlStatPayload.SUMMON_ARMOR_SCALE -> hydra.getSummonArmorScale();
            default -> 0.0f;
        };
    }

    private HydraEntity hydra() {
        if (minecraft == null || minecraft.level == null) return null;
        Entity entity = minecraft.level.getEntity(hydraId);
        return entity instanceof HydraEntity hydra ? hydra : null;
    }

    @Override
    public void tick() {
        super.tick();
        HydraEntity hydra = hydra();
        boolean available = hydra != null && !hydra.isRemoved();
        for (AbstractWidget widget : combatWidgets) widget.active = available;
        for (AbstractWidget widget : statWidgets) widget.active = available;
        if (aiButton != null && available) {
            aiButton.setMessage(Component.literal(hydra.isAdminAiPaused() ? "REANUDAR IA" : "PAUSAR IA"));
        }
        if (available) syncFieldsFromHydra(false);
    }

    private void syncFieldsFromHydra(boolean force) {
        HydraEntity hydra = hydra();
        if (hydra == null) return;
        sync(maxHealthField, hydra.getMaxHealth(), 0, force);
        sync(currentHealthField, hydra.getHealth(), 0, force);
        sync(damageField, hydra.getBaseDamageHearts(), 2, force);
        sync(roarImpulseField, hydra.getRoarImpulse(), 2, force);
        sync(summonHealthField, hydra.getSummonHealthScale(), 2, force);
        sync(summonDamageField, hydra.getSummonDamageScale(), 2, force);
        sync(summonArmorField, hydra.getSummonArmorScale(), 2, force);
    }

    private static void sync(EditBox field, float value, int decimals, boolean force) {
        if (field == null || (!force && field.isFocused())) return;
        String text = String.format(Locale.ROOT, "%." + decimals + "f", value);
        if (!text.equals(field.getValue())) field.setValue(text);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Explicit no-op: no vanilla blur/dim pass.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int width = panelWidth();
        int left = panelLeft();
        int top = panelTop();
        int right = left + width;
        int bottom = top + PANEL_HEIGHT;

        graphics.fill(left, top, right, bottom, 0xC0140A1D);
        graphics.fill(left, top, right, top + 1, 0xFFB744FF);
        graphics.fill(left, bottom - 1, right, bottom, 0xFF5C1D8A);
        graphics.drawCenteredString(font, title, this.width / 2, top + 4, 0xFFE7C7FF);

        HydraEntity hydra = hydra();
        if (hydra == null || hydra.isRemoved()) {
            graphics.drawCenteredString(font, Component.literal("Hydra #" + hydraId + " no disponible"),
                this.width / 2, top + 16, 0xFFFF6B6B);
        } else {
            String hp = String.format(Locale.ROOT, "#%d  VIDA %.1f/%.1f❤  DAÑO %.1f❤  IA %s",
                hydraId, hydra.getHealth() * 0.5f, hydra.getMaxHealthHearts(), hydra.getBaseDamageHearts(),
                hydra.isAdminAiPaused() ? "PAUSADA" : "ACTIVA");
            graphics.drawCenteredString(font, Component.literal(hp), this.width / 2, top + 16,
                hydra.isAdminAiPaused() ? 0xFFFFD166 : 0xFFFFFFFF);
        }

        if (tab == Tab.COMBAT) {
            drawSection(graphics, left, right, top + ROAR_LABEL_Y, "RUGIDOS", 0xFFC77DFF);
            drawSection(graphics, left, right, top + PHYSICAL_LABEL_Y, "ATAQUES FÍSICOS", 0xFF86E9FF);
            drawSection(graphics, left, right, top + RANGED_LABEL_Y, "ATAQUES A DISTANCIA", 0xFFFF70E3);
            drawSection(graphics, left, right, top + SUMMON_LABEL_Y, "INVOCACIONES", 0xFFD29BFF);
            drawSection(graphics, left, right, top + CONTROL_LABEL_Y, "CONTROL DEL BOSS", 0xFFFFD166);
        } else {
            drawSection(graphics, left, right, top + 49, "BOSS — EDICIÓN EN TIEMPO REAL", 0xFFFFD166);
            drawStatLabel(graphics, left + PANEL_PADDING, top + 64, "VIDA MÁX ❤");
            drawStatLabel(graphics, left + PANEL_PADDING, top + 88, "VIDA ACT ❤");
            drawStatLabel(graphics, left + PANEL_PADDING, top + 112, "DAÑO ❤");
            drawStatLabel(graphics, left + PANEL_PADDING, top + 136, "IMPULSO GRITO");
            drawSection(graphics, left, right, top + 156, "SUMMONS — MULTIPLICADORES", 0xFFC77DFF);
            drawStatLabel(graphics, left + PANEL_PADDING, top + 172, "SUMMON VIDA x");
            drawStatLabel(graphics, left + PANEL_PADDING, top + 196, "SUMMON DAÑO x");
            drawStatLabel(graphics, left + PANEL_PADDING, top + 220, "SUMMON ARMOR x");
            if (hydra != null) {
                String attacks = String.format(Locale.ROOT,
                    "Mordida %.1f❤ | Onda %.1f❤ | Orbe %.1f❤ | Cola %.1f❤ | Llama %.2f❤",
                    hydra.scaleDamage(14.0f) * 0.5f, hydra.scaleDamage(12.0f) * 0.5f,
                    hydra.scaleDamage(8.0f) * 0.5f, hydra.scaleDamage(2.0f) * 0.5f,
                    hydra.scaleDamage(1.0f) * 0.5f);
                graphics.drawCenteredString(font, Component.literal(attacks), this.width / 2, top + 247, 0xFFB9DFFF);
                graphics.drawCenteredString(font, Component.literal(String.format(Locale.ROOT,
                    "Impulso %.2f | Escala daño x%.2f | Torre %.1f❤ | Vela %.1f❤",
                    hydra.getRoarImpulse(), hydra.getDamageScale(), 22.0f * hydra.getSummonHealthScale(),
                    26.0f * hydra.getSummonHealthScale())), this.width / 2, top + 259, 0xFFD8B8FF);
            }
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawStatLabel(GuiGraphics graphics, int x, int y, String label) {
        graphics.drawString(font, label, x, y, 0xFFE7C7FF, false);
    }

    private void drawSection(GuiGraphics graphics, int left, int right, int y, String label, int color) {
        int labelWidth = font.width(label);
        int labelX = left + PANEL_PADDING;
        graphics.drawString(font, label, labelX, y, color, false);
        int lineStart = labelX + labelWidth + 5;
        if (lineStart < right - PANEL_PADDING) {
            graphics.fill(lineStart, y + 4, right - PANEL_PADDING, y + 5, (color & 0x00FFFFFF) | 0x77000000);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private enum Tab { COMBAT, STATS }
}
