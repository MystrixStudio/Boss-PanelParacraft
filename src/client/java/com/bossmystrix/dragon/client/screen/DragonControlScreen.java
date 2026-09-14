package com.bossmystrix.dragon.client.screen;

import com.bossmystrix.dragon.control.DragonControlAction;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.DragonBossState;
import com.bossmystrix.dragon.entity.DragonKind;
import com.bossmystrix.dragon.network.DragonControlActionPayload;
import com.bossmystrix.dragon.network.DragonControlStatPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * R79 — Dedicated Dragon panel.
 *
 * This screen intentionally does NOT reuse the Hydra panel layout. The Dragon has its own
 * three-tab workflow:
 *   CONTROL  -> state / tracker / movement / automation
 *   ATAQUES  -> Crystal ground + aerial techniques
 *   STATS    -> live HP / current HP / damage
 *
 * No fullscreen dim or blur is used.
 */
public final class DragonControlScreen extends Screen {
    private static final int WIDTH = 632;
    private static final int HEIGHT = 392;
    private static final int HEADER_H = 60;
    private static final int TAB_H = 18;
    private static final int BUTTON_H = 20;
    private static final int GAP = 7;

    private static final int PANEL_BG = 0xEE0B1019;
    private static final int HEADER_BG = 0xF51A1026;
    private static final int SECTION_BG = 0xC8141924;
    private static final int BORDER = 0xFF8956D8;
    private static final int ACCENT = 0xFFB990FF;
    private static final int TEXT = 0xFFF4EEFF;
    private static final int MUTED = 0xFFB7B3C5;
    private static final int GOLD = 0xFFFFD478;

    private final int dragonId;

    private final List<AbstractWidget> controlWidgets = new ArrayList<>();
    private final List<AbstractWidget> attackWidgets = new ArrayList<>();
    private final List<AbstractWidget> statWidgets = new ArrayList<>();
    private final List<EditBox> statFields = new ArrayList<>();

    private final List<Button> crystalAirButtons = new ArrayList<>();
    private final List<Button> crystalGroundButtons = new ArrayList<>();
    private final List<Button> thunderAttackButtons = new ArrayList<>(); // legacy R82 compatibility
    private final List<Button> thunderGroundButtons = new ArrayList<>();
    private final List<Button> thunderAirButtons = new ArrayList<>();

    private Tab tab = Tab.CONTROL;
    private Button controlTab;
    private Button attacksTab;
    private Button statsTab;

    private Button wakeButton;
    private Button sleepButton;
    private Button autoButton;
    private Button crystalTargetButton;
    private Button crystalMultiTargetButton;
    private Button crystalNoDelayButton;
    private Button crystalIdleButton;
    private Button crystalWalkButton;
    private Button crystalSprintButton;
    private Button takeoffButton;
    private Button landButton;
    private Button diveButton;
    private Button projectileButton;
    private Button thunderIdleButton;
    private Button thunderRunButton;
    private Button thunderFlyUpButton;
    private Button thunderFlyDownButton;
    private Button thunderBeamButton;

    private EditBox maxHealthField;
    private EditBox currentHealthField;
    private EditBox damageField;
    private EditBox flightHeightField;
    private EditBox flightSpeedField;
    private EditBox orbitRadiusField;

    public DragonControlScreen(int dragonId) {
        super(Component.literal("PANEL DRAGON"));
        this.dragonId = dragonId;
    }

    private int left() {
        return (width - Math.min(WIDTH, width - 8)) / 2;
    }

    private int panelWidth() {
        return Math.min(WIDTH, width - 8);
    }

    private int top() {
        return Math.max(4, (height - HEIGHT) / 2);
    }

    @Override
    protected void init() {
        controlWidgets.clear();
        attackWidgets.clear();
        statWidgets.clear();
        statFields.clear();
        crystalAirButtons.clear();
        crystalGroundButtons.clear();
        thunderAttackButtons.clear();
        thunderGroundButtons.clear();
        thunderAirButtons.clear();

        int x = left();
        int y = top();
        int w = panelWidth();

        // Dedicated Dragon navigation — visually and structurally different from Hydra.
        controlTab = addRenderableWidget(Button.builder(Component.literal("CONTROL"), b -> setTab(Tab.CONTROL))
            .bounds(x + 18, y + 64, 104, TAB_H).build());
        attacksTab = addRenderableWidget(Button.builder(Component.literal("ATAQUES"), b -> setTab(Tab.ATTACKS))
            .bounds(x + 128, y + 64, 104, TAB_H).build());
        statsTab = addRenderableWidget(Button.builder(Component.literal("STATS"), b -> setTab(Tab.STATS))
            .bounds(x + 238, y + 64, 104, TAB_H).build());

        addRenderableWidget(Button.builder(Component.literal("X"), b -> onClose())
            .bounds(x + w - 25, y + 8, 17, 17).build());

        buildControlTab(x, y, w);
        buildAttackTab(x, y, w);
        buildStatsTab(x, y, w);

        setTab(tab);
        refreshButtons();

        AbstractDragonBossEntity initialDragon = dragon();
        if (initialDragon != null) syncLiveFields(initialDragon, true);
    }

    private void buildControlTab(int x, int y, int w) {
        int contentX = x + 18;
        int contentY = y + 100;
        int colW = (w - 36 - GAP * 3) / 4;
        int x1 = contentX;
        int x2 = x1 + colW + GAP;
        int x3 = x2 + colW + GAP;
        int x4 = x3 + colW + GAP;

        wakeButton = addControl(button(x1, contentY, colW, "DESPERTAR", DragonControlAction.WAKE));
        sleepButton = addControl(button(x2, contentY, colW, "DORMIR", DragonControlAction.SLEEP));
        autoButton = addControl(button(x3, contentY, colW, "AUTO IA", DragonControlAction.TOGGLE_AUTO_AI));
        crystalTargetButton = addControl(button(x4, contentY, colW, "CAMBIAR TRACKER", DragonControlAction.CRYSTAL_CHANGE_TARGET));

        takeoffButton = addControl(button(x1, contentY + 34, colW, "DESPEGAR", DragonControlAction.TAKEOFF));
        landButton = addControl(button(x2, contentY + 34, colW, "ATERRIZAR", DragonControlAction.LAND));
        diveButton = addControl(button(x3, contentY + 34, colW, "PICADA", DragonControlAction.DIVE));
        crystalIdleButton = addControl(button(x4, contentY + 34, colW, "IDLE TIERRA", DragonControlAction.CRYSTAL_IDLE));

        crystalSprintButton = addControl(button(x1, contentY + 68, colW, "SPRINT / EMBESTIDA", DragonControlAction.CRYSTAL_SPRINT));
        crystalMultiTargetButton = addControl(button(x2, contentY + 68, colW, "MULTITARGET", DragonControlAction.CRYSTAL_TOGGLE_MULTI_TARGET));
        crystalNoDelayButton = addControl(button(x3, contentY + 68, colW, "SIN DELAY", DragonControlAction.CRYSTAL_TOGGLE_NO_DELAY));

        // Thunder has a dedicated movement layer. These deliberately share layout slots with
        // Crystal-only widgets; updateVisibility() exposes only the controls for the active kind.
        thunderIdleButton = addControl(button(x4, contentY + 34, colW, "IDLE THUNDER", DragonControlAction.THUNDER_IDLE));
        thunderRunButton = addControl(button(x1, contentY + 68, colW, "RUN + METEOROS", DragonControlAction.THUNDER_RUN));
        thunderFlyUpButton = addControl(button(x2, contentY + 68, colW, "FLY UP", DragonControlAction.THUNDER_FLY_UP));
        thunderFlyDownButton = addControl(button(x3, contentY + 68, colW, "FLY DOWN", DragonControlAction.THUNDER_FLY_DOWN));

        // Kept hidden for backward compatibility; R62 removed manual WALK from gameplay controls.
        crystalWalkButton = addControl(button(-10000, -10000, 1, "LEGACY WALK", DragonControlAction.CRYSTAL_WALK));
    }

    private void buildAttackTab(int x, int y, int w) {
        int contentX = x + 18;
        int contentY = y + 102;
        int colW = (w - 36 - GAP * 3) / 4;
        int row = 27;

        int x1 = contentX;
        int x2 = x1 + colW + GAP;
        int x3 = x2 + colW + GAP;
        int x4 = x3 + colW + GAP;

        // Shared Crystal projectile slot. Thunder R83 has an explicit 30-technique arsenal below.
        projectileButton = addAttack(button(x1, contentY, colW, "BOLAS 3D", DragonControlAction.PROJECTILE));
        thunderBeamButton = addAttack(button(-10000, -10000, 1, "LEGACY RAYO", DragonControlAction.THUNDER_BEAM));

        // R83 THUNDER — 10 terrestrial techniques. 3 rows, first ten slots.
        thunderGroundButtons.add(addAttack(button(x1, contentY, colW, "T1 RIFT SPRINT", DragonControlAction.THUNDER_GROUND_RIFT_SPRINT)));
        thunderGroundButtons.add(addAttack(button(x2, contentY, colW, "T2 ELEVAR REALIDAD", DragonControlAction.THUNDER_GROUND_REALITY_HEAVE)));
        thunderGroundButtons.add(addAttack(button(x3, contentY, colW, "T3 JAULA VIOLETA", DragonControlAction.THUNDER_GROUND_VIOLET_CAGE)));
        thunderGroundButtons.add(addAttack(button(x4, contentY, colW, "T4 CADENA ARC", DragonControlAction.THUNDER_GROUND_CHAIN_ARC)));
        thunderGroundButtons.add(addAttack(button(x1, contentY + row, colW, "T5 GRAVEDAD INV", DragonControlAction.THUNDER_GROUND_GRAVITY_REVERSAL)));
        thunderGroundButtons.add(addAttack(button(x2, contentY + row, colW, "T6 ANILLOS ROTO", DragonControlAction.THUNDER_GROUND_SHATTER_RINGS)));
        thunderGroundButtons.add(addAttack(button(x3, contentY + row, colW, "T7 MAW SWEEP", DragonControlAction.THUNDER_GROUND_MAW_SWEEP)));
        thunderGroundButtons.add(addAttack(button(x4, contentY + row, colW, "T8 MINAS THUNDER", DragonControlAction.THUNDER_GROUND_THUNDER_MINES)));
        thunderGroundButtons.add(addAttack(button(x1, contentY + row * 2, colW, "T9 LANZAS RIFT", DragonControlAction.THUNDER_GROUND_RIFT_SPEARS)));
        thunderGroundButtons.add(addAttack(button(x2, contentY + row * 2, colW, "T10 CATACLYSM RUN", DragonControlAction.THUNDER_GROUND_CATACLYSM_RUN)));

        // R83 THUNDER — 20 aerial techniques. 5 rows = exactly twenty slots.
        int airY = contentY + row * 3;
        thunderAirButtons.add(addAttack(button(x1, airY, colW, "A1 MULTISHOT FURY", DragonControlAction.THUNDER_AIR_MULTISHOT_FURY)));
        thunderAirButtons.add(addAttack(button(x2, airY, colW, "A2 FURIA 360", DragonControlAction.THUNDER_AIR_RAGE_360)));
        thunderAirButtons.add(addAttack(button(x3, airY, colW, "A3 MULTI RAYO", DragonControlAction.THUNDER_AIR_MULTI_BEAM)));
        thunderAirButtons.add(addAttack(button(x4, airY, colW, "A4 SKY RAIN", DragonControlAction.THUNDER_AIR_SKY_RAIN)));
        thunderAirButtons.add(addAttack(button(x1, airY + row, colW, "A5 CORONA REALIDAD", DragonControlAction.THUNDER_AIR_REALITY_CROWN)));
        thunderAirButtons.add(addAttack(button(x2, airY + row, colW, "A6 REALITY LIFT", DragonControlAction.THUNDER_AIR_REALITY_LIFT)));
        thunderAirButtons.add(addAttack(button(x3, airY + row, colW, "A7 ESPIRAL ORBITAL", DragonControlAction.THUNDER_AIR_ORBITAL_SPIRAL)));
        thunderAirButtons.add(addAttack(button(x4, airY + row, colW, "A8 LANZAS CELEST", DragonControlAction.THUNDER_AIR_CELESTIAL_LANCES)));
        thunderAirButtons.add(addAttack(button(x1, airY + row * 2, colW, "A9 RED THUNDER", DragonControlAction.THUNDER_AIR_THUNDER_WEB)));
        thunderAirButtons.add(addAttack(button(x2, airY + row * 2, colW, "A10 GRAVEDAD INV", DragonControlAction.THUNDER_AIR_GRAVITY_INVERSION)));
        thunderAirButtons.add(addAttack(button(x3, airY + row * 2, colW, "A11 VOID CORRIDOR", DragonControlAction.THUNDER_AIR_VOID_CORRIDOR)));
        thunderAirButtons.add(addAttack(button(x4, airY + row * 2, colW, "A12 PRISM CROSS", DragonControlAction.THUNDER_AIR_PRISM_CROSS)));
        thunderAirButtons.add(addAttack(button(x1, airY + row * 3, colW, "A13 STARFALL", DragonControlAction.THUNDER_AIR_STARFALL_CARPET)));
        thunderAirButtons.add(addAttack(button(x2, airY + row * 3, colW, "A14 HALO COLLAPSE", DragonControlAction.THUNDER_AIR_HALO_COLLAPSE)));
        thunderAirButtons.add(addAttack(button(x3, airY + row * 3, colW, "A15 SHARDS DIMENS", DragonControlAction.THUNDER_AIR_DIMENSION_SHARDS)));
        thunderAirButtons.add(addAttack(button(x4, airY + row * 3, colW, "A16 TWIN SWEEP", DragonControlAction.THUNDER_AIR_TWIN_SWEEP)));
        thunderAirButtons.add(addAttack(button(x1, airY + row * 4, colW, "A17 SKY PRISON", DragonControlAction.THUNDER_AIR_SKY_PRISON)));
        thunderAirButtons.add(addAttack(button(x2, airY + row * 4, colW, "A18 THUNDER NOVA", DragonControlAction.THUNDER_AIR_THUNDER_NOVA)));
        thunderAirButtons.add(addAttack(button(x3, airY + row * 4, colW, "A19 REALITY WAVE", DragonControlAction.THUNDER_AIR_REALITY_WAVE)));
        thunderAirButtons.add(addAttack(button(x4, airY + row * 4, colW, "A20 FINAL CATACL", DragonControlAction.THUNDER_AIR_FINAL_CALAMITY)));
        crystalGroundButtons.add(addAttack(button(x2, contentY, colW, "NOVA EXPANSIVA", DragonControlAction.CRYSTAL_NOVA)));
        crystalGroundButtons.add(addAttack(button(x3, contentY, colW, "REPULSION 360", DragonControlAction.CRYSTAL_REPULSION)));
        crystalAirButtons.add(addAttack(button(x4, contentY, colW, "LLUVIA INMENSA", DragonControlAction.CRYSTAL_BARRAGE)));

        crystalAirButtons.add(addAttack(button(x1, contentY + row, colW, "METEOROS", DragonControlAction.CRYSTAL_METEOR_STORM)));
        crystalAirButtons.add(addAttack(button(x2, contentY + row, colW, "FUEGO CRUZADO", DragonControlAction.CRYSTAL_CROSSFIRE)));
        crystalAirButtons.add(addAttack(button(x3, contentY + row, colW, "BOMBARDEO LINEAL", DragonControlAction.CRYSTAL_CARPET_BOMB)));
        crystalAirButtons.add(addAttack(button(x4, contentY + row, colW, "CAZADOR", DragonControlAction.CRYSTAL_HUNTER_BURST)));

        crystalAirButtons.add(addAttack(button(x1, contentY + row * 2, colW, "TORMENTA ESPIRAL", DragonControlAction.CRYSTAL_SPIRAL_STORM)));
        crystalAirButtons.add(addAttack(button(x2, contentY + row * 2, colW, "CIELO + LLUVIA", DragonControlAction.CRYSTAL_SKYFALL_BARRAGE)));
        crystalAirButtons.add(addAttack(button(x3, contentY + row * 2, colW, "ZONA SEGURA", DragonControlAction.CRYSTAL_SAFE_ZONE_COLLAPSE)));
        crystalAirButtons.add(addAttack(button(x4, contentY + row * 2, colW, "COLAPSO SECTORES", DragonControlAction.CRYSTAL_SECTOR_COLLAPSE)));

        crystalAirButtons.add(addAttack(button(x1, contentY + row * 3, colW, "ANILLO CERRANTE", DragonControlAction.CRYSTAL_CLOSING_RING)));
        crystalAirButtons.add(addAttack(button(x2, contentY + row * 3, colW, "FALLAS CRISTAL", DragonControlAction.CRYSTAL_FAULT_LINES)));
        crystalAirButtons.add(addAttack(button(x3, contentY + row * 3, colW, "CRUZ ROTATORIA", DragonControlAction.CRYSTAL_ROTATING_CROSS)));
        crystalAirButtons.add(addAttack(button(x4, contentY + row * 3, colW, "MURO BARREDOR", DragonControlAction.CRYSTAL_MOVING_WALL)));

        crystalAirButtons.add(addAttack(button(x1, contentY + row * 4, colW, "REJILLA MORTAL", DragonControlAction.CRYSTAL_GRID_EXECUTION)));
        crystalAirButtons.add(addAttack(button(x2, contentY + row * 4, colW, "MINAS CRISTAL", DragonControlAction.CRYSTAL_MINES)));
        crystalAirButtons.add(addAttack(button(x3, contentY + row * 4, colW, "CATACLISMO", DragonControlAction.CRYSTAL_CATACLYSM)));

    }

    private void buildStatsTab(int x, int y, int w) {
        int startX = x + 54;
        int startY = y + 120;

        maxHealthField = addStatRow(startX, startY, "VIDA MAX", DragonControlStatPayload.MAX_HEALTH, 100.0);
        currentHealthField = addStatRow(startX, startY + 48, "VIDA ACT", DragonControlStatPayload.CURRENT_HEALTH, 50.0);
        damageField = addStatRow(startX, startY + 96, "DANO", DragonControlStatPayload.ATTACK_DAMAGE, 1.0);
        flightHeightField = addStatRow(startX, startY + 144, "ALTURA VUELO", DragonControlStatPayload.FLIGHT_HEIGHT, 2.0);
        flightSpeedField = addStatRow(startX, startY + 192, "VEL VUELO", DragonControlStatPayload.FLIGHT_SPEED, 0.10);
        orbitRadiusField = addStatRow(startX, startY + 240, "RADIO ORBITA", DragonControlStatPayload.ORBIT_RADIUS, 2.0);
    }

    private Button button(int x, int y, int width, String text, DragonControlAction action) {
        return Button.builder(Component.literal(text), b -> send(action))
            .bounds(x, y, Math.max(1, width), BUTTON_H).build();
    }

    private Button addControl(Button button) {
        controlWidgets.add(button);
        return addRenderableWidget(button);
    }

    private Button addAttack(Button button) {
        attackWidgets.add(button);
        return addRenderableWidget(button);
    }

    private EditBox addStatRow(int x, int y, String label, int statId, double step) {
        int labelWidth = 92;
        int minusX = x + labelWidth;
        int fieldX = minusX + 31;
        int plusX = fieldX + 190;
        int applyX = plusX + 31;

        Button minus = Button.builder(Component.literal("-"), b -> adjustStat(statId, -step))
            .bounds(minusX, y, 26, BUTTON_H).build();
        statWidgets.add(minus);
        addRenderableWidget(minus);

        EditBox field = new EditBox(font, fieldX, y, 186, BUTTON_H, Component.literal(label));
        field.setMaxLength(64);
        field.setFilter(value -> value.isEmpty() || value.matches("[0-9]*([.][0-9]*)?([eE][+-]?[0-9]*)?"));
        statWidgets.add(field);
        statFields.add(field);
        addRenderableWidget(field);

        Button plus = Button.builder(Component.literal("+"), b -> adjustStat(statId, step))
            .bounds(plusX, y, 26, BUTTON_H).build();
        statWidgets.add(plus);
        addRenderableWidget(plus);

        Button apply = Button.builder(Component.literal("APLICAR"), b -> applyField(statId, field))
            .bounds(applyX, y, 72, BUTTON_H).build();
        statWidgets.add(apply);
        addRenderableWidget(apply);

        return field;
    }

    private void setTab(Tab newTab) {
        tab = newTab;
        if (controlTab != null) controlTab.active = tab != Tab.CONTROL;
        if (attacksTab != null) attacksTab.active = tab != Tab.ATTACKS;
        if (statsTab != null) statsTab.active = tab != Tab.STATS;

        updateVisibility();
        if (tab != Tab.STATS) {
            for (EditBox field : statFields) field.setFocused(false);
        }
    }

    private void updateVisibility() {
        boolean control = tab == Tab.CONTROL;
        boolean attacks = tab == Tab.ATTACKS;
        boolean stats = tab == Tab.STATS;

        for (AbstractWidget widget : controlWidgets) widget.visible = control;
        for (AbstractWidget widget : attackWidgets) widget.visible = attacks;
        for (AbstractWidget widget : statWidgets) widget.visible = stats;

        AbstractDragonBossEntity dragon = dragon();
        boolean crystal = dragon != null && dragon.dragonKind() == DragonKind.CRYSTAL;
        boolean thunder = dragon != null && dragon.dragonKind() == DragonKind.THUNDER;

        // Crystal-only widgets.
        if (crystalTargetButton != null) crystalTargetButton.visible = control && crystal;
        if (crystalMultiTargetButton != null) crystalMultiTargetButton.visible = control && crystal;
        if (crystalNoDelayButton != null) crystalNoDelayButton.visible = control && crystal;
        if (crystalIdleButton != null) crystalIdleButton.visible = control && crystal;
        if (crystalSprintButton != null) crystalSprintButton.visible = control && crystal;
        if (crystalWalkButton != null) crystalWalkButton.visible = false;

        for (Button button : crystalGroundButtons) button.visible = attacks && crystal;
        for (Button button : crystalAirButtons) button.visible = attacks && crystal;

        if (thunderIdleButton != null) thunderIdleButton.visible = control && thunder;
        if (thunderRunButton != null) thunderRunButton.visible = control && thunder;
        if (thunderFlyUpButton != null) thunderFlyUpButton.visible = control && thunder;
        if (thunderFlyDownButton != null) thunderFlyDownButton.visible = control && thunder;
        if (thunderBeamButton != null) thunderBeamButton.visible = false;
        for (Button button : thunderAttackButtons) button.visible = false;
        for (Button button : thunderGroundButtons) button.visible = attacks && thunder;
        for (Button button : thunderAirButtons) button.visible = attacks && thunder;

        if (projectileButton != null) projectileButton.visible = attacks && crystal;
    }

    private void sendStat(int statId, double value) {
        ClientPlayNetworking.send(new DragonControlStatPayload(dragonId, statId, value));
    }

    private void applyField(int statId, EditBox field) {
        try {
            double value = Double.parseDouble(field.getValue());
            if (Double.isFinite(value)) sendStat(statId, value);
        } catch (NumberFormatException ignored) {
        }
    }

    private void adjustStat(int statId, double delta) {
        AbstractDragonBossEntity dragon = dragon();
        if (dragon == null) return;

        double current = switch (statId) {
            case DragonControlStatPayload.MAX_HEALTH -> dragon.getMaxHealth();
            case DragonControlStatPayload.CURRENT_HEALTH -> dragon.getHealth();
            case DragonControlStatPayload.ATTACK_DAMAGE -> dragon.liveAttackDamage();
            case DragonControlStatPayload.FLIGHT_HEIGHT -> dragon.liveFlightHeight();
            case DragonControlStatPayload.FLIGHT_SPEED -> dragon.liveFlightSpeed();
            case DragonControlStatPayload.ORBIT_RADIUS -> dragon.liveOrbitRadius();
            default -> 0.0;
        };

        double next = Math.max(statId == DragonControlStatPayload.ATTACK_DAMAGE ? 0.0 : 0.5, current + delta);
        sendStat(statId, next);
    }

    private void syncLiveFields(AbstractDragonBossEntity dragon, boolean force) {
        syncField(maxHealthField, dragon.getMaxHealth(), force);
        syncField(currentHealthField, dragon.getHealth(), force);
        syncField(damageField, dragon.liveAttackDamage(), force);
        syncField(flightHeightField, dragon.liveFlightHeight(), force);
        syncField(flightSpeedField, dragon.liveFlightSpeed(), force);
        syncField(orbitRadiusField, dragon.liveOrbitRadius(), force);
    }

    private static void syncField(EditBox field, double value, boolean force) {
        if (field == null || (!force && field.isFocused())) return;

        String text;
        double abs = Math.abs(value);
        if (abs >= 1.0e9) text = String.format(Locale.ROOT, "%.6e", value);
        else if (Math.rint(value) == value) text = String.format(Locale.ROOT, "%.0f", value);
        else text = String.format(Locale.ROOT, "%.2f", value);

        if (!text.equals(field.getValue())) field.setValue(text);
    }

    private void send(DragonControlAction action) {
        ClientPlayNetworking.send(new DragonControlActionPayload(dragonId, action.networkId()));
    }

    private AbstractDragonBossEntity dragon() {
        if (minecraft == null || minecraft.level == null) return null;
        Entity entity = minecraft.level.getEntity(dragonId);
        return entity instanceof AbstractDragonBossEntity dragon ? dragon : null;
    }

    @Override
    public void tick() {
        super.tick();
        refreshButtons();

        AbstractDragonBossEntity dragon = dragon();
        if (dragon == null) {
            onClose();
        } else {
            syncLiveFields(dragon, false);
        }
    }

    private void refreshButtons() {
        AbstractDragonBossEntity dragon = dragon();
        if (dragon == null || wakeButton == null) return;

        DragonBossState state = dragon.bossState();
        boolean crystal = dragon.dragonKind() == DragonKind.CRYSTAL;
        boolean thunder = dragon.dragonKind() == DragonKind.THUNDER;
        boolean activeCombat = state != DragonBossState.SLEEPING && state != DragonBossState.WAKING;
        boolean noDelay = crystal && dragon.isCrystalNoDelayEnabled();
        boolean actionFree = !dragon.hasActiveAction() || noDelay;
        boolean crystalCharging = crystal && dragon.isCrystalCharging();

        wakeButton.active = state == DragonBossState.SLEEPING;
        sleepButton.active = state != DragonBossState.SLEEPING;
        autoButton.active = state != DragonBossState.SLEEPING;
        autoButton.setMessage(Component.literal(dragon.isAutoAiEnabled() ? "AUTO IA: ON" : "AUTO IA: OFF"));

        crystalTargetButton.active = crystal && activeCombat;
        crystalMultiTargetButton.active = crystal && activeCombat;
        crystalMultiTargetButton.setMessage(Component.literal(
            dragon.isCrystalMultiTargetEnabled() ? "MULTITARGET: ON" : "MULTITARGET: OFF"));

        crystalNoDelayButton.active = crystal && activeCombat;
        crystalNoDelayButton.setMessage(Component.literal(noDelay ? "SIN DELAY: ON" : "SIN DELAY: OFF"));

        crystalIdleButton.active = crystal && state == DragonBossState.GROUND;
        crystalWalkButton.active = false;
        crystalSprintButton.active = crystal && state == DragonBossState.GROUND
            && (!crystalCharging || noDelay) && actionFree;

        if (crystal) {
            int technique = dragon.crystalGroundTechnique();
            crystalIdleButton.setMessage(Component.literal(
                technique == 1 && !crystalCharging ? "IDLE TIERRA [ON]" : "IDLE TIERRA"));
            crystalSprintButton.setMessage(Component.literal(
                crystalCharging ? "SPRINT / EMBESTIDA [CARGA]" : "SPRINT / EMBESTIDA"));
        }

        takeoffButton.active = state == DragonBossState.GROUND;
        landButton.active = state.airborne() && state != DragonBossState.LANDING;
        diveButton.active = state == DragonBossState.FLYING && actionFree;

        if (thunder) {
            int groundMode = dragon.thunderGroundMode();
            thunderIdleButton.active = state == DragonBossState.GROUND;
            thunderRunButton.active = state == DragonBossState.GROUND;
            thunderFlyUpButton.active = state == DragonBossState.GROUND || state == DragonBossState.FLYING;
            thunderFlyDownButton.active = state == DragonBossState.FLYING || state == DragonBossState.TAKEOFF;
            thunderBeamButton.active = false;
            for (Button button : thunderAttackButtons) button.active = false;
            for (Button button : thunderGroundButtons) {
                button.active = state == DragonBossState.GROUND && actionFree;
            }
            for (Button button : thunderAirButtons) {
                button.active = state == DragonBossState.FLYING && actionFree;
            }
            thunderIdleButton.setMessage(Component.literal(groundMode == 1 ? "IDLE THUNDER [ON]" : "IDLE THUNDER"));
            thunderRunButton.setMessage(Component.literal(groundMode == 2 ? "RUN + METEOROS [ON]" : "RUN + METEOROS"));
        }

        projectileButton.active = crystal && state == DragonBossState.FLYING && actionFree;
        projectileButton.setMessage(Component.literal("BOLAS 3D"));

        for (Button button : crystalAirButtons) {
            button.active = crystal && state == DragonBossState.FLYING && actionFree;
        }
        for (Button button : crystalGroundButtons) {
            button.active = crystal && state == DragonBossState.GROUND
                && actionFree && (!crystalCharging || noDelay);
        }


        updateVisibility();
    }

    private String baseAnimationLabel(AbstractDragonBossEntity dragon) {
        DragonBossState state = dragon.bossState();
        if (dragon.dragonKind() == DragonKind.THUNDER) {
            String base = switch (state) {
                case SLEEPING -> "sleep_hold";
                case WAKING -> "Sleep_up";
                case DIVING -> "dive";
                case TAKEOFF -> "fly + fly_up";
                case FLYING -> "fly";
                case LANDING -> "fly + fly_down";
                case GROUND -> {
                    if (dragon.thunderGroundMode() == 2) yield "run";
                    Vec3 velocity = dragon.getDeltaMovement();
                    double horizontal = velocity.x * velocity.x + velocity.z * velocity.z;
                    yield horizontal > 0.010 ? "run" : "idle";
                }
            };
            String overlay = switch (dragon.thunderActionPhase()) {
                case 1 -> "attack_start";
                case 2 -> "attack_hold";
                case 3 -> "attack_stop";
                case 4 -> "projectile";
                case 5 -> "projectile_fly";
                case 6 -> "death -> rage_forward";
                case 7 -> "death_hold / FURIA 360";
                case 8 -> "death_reverse";
                default -> "";
            };
            return overlay.isEmpty() ? base : base + " + " + overlay;
        }

        return switch (state) {
            case SLEEPING -> "sleep_hold";
            case WAKING -> "sleep_up";
            case DIVING -> "dive";
            case TAKEOFF, FLYING, LANDING -> "fly_idle / Blockbench 30 FPS";
            case GROUND -> {
                if (dragon.isCrystalCharging()) yield "sprint";
                int manual = dragon.crystalGroundTechnique();
                if (manual == 1) yield "idle";
                Vec3 velocity = dragon.getDeltaMovement();
                double horizontal = velocity.x * velocity.x + velocity.z * velocity.z;
                if (horizontal <= 0.010) yield "idle";
                yield "walk / sprint";
            }
        };
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Deliberately transparent to gameplay. No dim/blur.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = left();
        int y = top();
        int w = panelWidth();

        // Dragon-specific frame.
        graphics.fill(x, y, x + w, y + HEIGHT, PANEL_BG);
        graphics.fill(x, y, x + w, y + HEADER_H, HEADER_BG);
        graphics.fill(x, y, x + w, y + 2, BORDER);
        graphics.fill(x, y + HEADER_H - 1, x + w, y + HEADER_H, 0xFF39284D);

        AbstractDragonBossEntity dragon = dragon();
        String name = dragon == null ? "DRAGON BOSS" : dragon.dragonKind().displayName().toUpperCase();
        String state = dragon == null ? "SIN ENTIDAD" : dragon.bossStateLabel();
        String animation = dragon == null ? "-" : baseAnimationLabel(dragon);

        graphics.drawString(font, "◆ " + name, x + 18, y + 12, TEXT, false);
        graphics.drawString(font, "ESTADO  " + state, x + 18, y + 29, ACCENT, false);
        graphics.drawString(font, "ANIM  " + animation, x + 18, y + 43, MUTED, false);

        if (dragon != null) {
            String live = String.format(Locale.ROOT, "HP %.1f / %.1f    DANO %.2f",
                dragon.getHealth(), dragon.getMaxHealth(), dragon.liveAttackDamage());
            int liveWidth = font.width(live);
            graphics.drawString(font, live, x + w - liveWidth - 38, y + 29, GOLD, false);
        }

        // Tab-local section framing makes this panel look nothing like Hydra's compact bottom panel.
        int bodyX = x + 12;
        int bodyY = y + 92;
        graphics.fill(bodyX, bodyY, x + w - 12, y + HEIGHT - 12, SECTION_BG);

        if (tab == Tab.CONTROL) {
            graphics.drawString(font, "CONTROL DE ESTADO Y MOVIMIENTO", x + 18, y + 88, TEXT, false);
            String help = dragon != null && dragon.dragonKind() == DragonKind.THUNDER
                ? "Thunder: RUN orbita + meteoros; FLY UP/DOWN conserva FLY como locomocion base."
                : "Tracker, IA, vuelo y modos del Crystal se controlan aqui.";
            graphics.drawString(font, help, x + 18, y + 205, MUTED, false);
        } else if (tab == Tab.ATTACKS) {
            graphics.drawString(font, "ARSENAL DEL DRAGON", x + 18, y + 88, TEXT, false);
            if (dragon != null && dragon.dragonKind() == DragonKind.CRYSTAL) {
                graphics.drawString(font,
                    "Los ataques se habilitan segun TIERRA / VUELO. SIN DELAY permite combinaciones R77.",
                    x + 18, y + 274, MUTED, false);
            } else if (dragon != null && dragon.dragonKind() == DragonKind.THUNDER) {
                graphics.drawString(font,
                    "R83: 10 TIERRA + 20 AIRE. Morado/azul, realidad, rayos, combinaciones simultaneas.",
                    x + 18, y + 322, MUTED, false);
            }
        } else {
            graphics.drawString(font, "ESTADISTICAS EN VIVO", x + 18, y + 88, TEXT, false);
            graphics.drawString(font, "VIDA MAX", x + 54, y + 124, ACCENT, false);
            graphics.drawString(font, "VIDA ACT", x + 54, y + 172, ACCENT, false);
            graphics.drawString(font, "DANO", x + 54, y + 220, ACCENT, false);
            graphics.drawString(font, "ALTURA VUELO", x + 54, y + 268, ACCENT, false);
            graphics.drawString(font, "VEL VUELO", x + 54, y + 316, ACCENT, false);
            graphics.drawString(font, "RADIO ORBITA", x + 54, y + 364, ACCENT, false);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private enum Tab {
        CONTROL,
        ATTACKS,
        STATS
    }
}
