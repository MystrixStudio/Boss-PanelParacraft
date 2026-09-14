package com.bossmystrix.submarine;

import java.util.Locale;

/** Stable network/save identifiers for every submarine paint variant. */
public enum SubmarineColor {
    ORIGINAL("original", "Original"),
    ROJO("rojo", "Rojo"),
    AZUL("azul", "Azul"),
    VERDE("verde", "Verde"),
    MORADO("morado", "Morado"),
    CYAN_TURQUESA("cyan_turquesa", "Cyan turquesa"),
    NARANJA("naranja", "Naranja"),
    ROSA_MAGENTA("rosa_magenta", "Rosa magenta"),
    BLANCO_PLATA("blanco_plata", "Blanco plata"),
    CARMESI_OSCURO("carmesi_oscuro", "Carmesí oscuro"),
    MULTICOLOR("multicolor", "Multicolor");

    private static final SubmarineColor[] VALUES = values();

    private final String id;
    private final String displayName;

    SubmarineColor(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public int networkId() {
        return ordinal();
    }

    public static SubmarineColor byNetworkId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : ORIGINAL;
    }

    public static SubmarineColor byId(String id) {
        if (id == null) return ORIGINAL;
        String normalized = id.toLowerCase(Locale.ROOT);
        for (SubmarineColor color : VALUES) {
            if (color.id.equals(normalized)) return color;
        }
        return ORIGINAL;
    }
}
