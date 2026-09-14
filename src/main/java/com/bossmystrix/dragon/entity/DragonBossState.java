package com.bossmystrix.dragon.entity;

public enum DragonBossState {
    SLEEPING(0, "DORMIDO"),
    WAKING(1, "DESPERTANDO"),
    GROUND(2, "TIERRA"),
    TAKEOFF(3, "DESPEGANDO"),
    FLYING(4, "VOLANDO"),
    DIVING(5, "PICADA"),
    LANDING(6, "ATERRIZANDO");

    private final int id;
    private final String label;

    DragonBossState(int id, String label) {
        this.id = id;
        this.label = label;
    }

    public int id() { return id; }
    public String label() { return label; }

    public static DragonBossState byId(int id) {
        for (DragonBossState state : values()) if (state.id == id) return state;
        return SLEEPING;
    }

    public boolean airborne() {
        return this == TAKEOFF || this == FLYING || this == DIVING || this == LANDING;
    }
}
