package com.bossmystrix.hydra.control;

/**
 * Server-authoritative actions exposed by the operator Hydra control panel.
 * Network IDs are explicit so adding/reordering enum constants never changes the protocol.
 */
public enum HydraControlAction {
    ROAR(1),
    GROUND_ATTACK(2),
    SUMMON_WAVE(3),
    LEAP_LEFT(4),
    LEAP_RIGHT(5),
    STOMP_LEFT(6),
    STOMP_RIGHT(7),
    TAIL_LEFT(8),
    TAIL_RIGHT(9),
    FLAME_HEAD_1(10),
    FLAME_HEAD_4(11),
    TOGGLE_AI(12),
    HEAL_25(13),
    KILL_SUMMONS(14),
    TARGET_NEXT(15),
    RESET_ACTIONS(16),
    LANDING_WAVE(17),
    DRAGON_FIREBALL(18),
    CANDLE_AMBUSH(19),
    PRESSURE_COMBO(20),
    BITE(21),
    PURPLE_FAN(22),
    PURPLE_CROSSFIRE(23),
    ROAR_ABYSSAL(24),
    ROAR_INVERTED(25),
    ROAR_REPULSOR(26);

    private final int networkId;

    HydraControlAction(int networkId) {
        this.networkId = networkId;
    }

    public int networkId() {
        return networkId;
    }

    public static HydraControlAction fromNetworkId(int id) {
        for (HydraControlAction action : values()) {
            if (action.networkId == id) return action;
        }
        return null;
    }
}
