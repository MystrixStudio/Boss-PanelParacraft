package com.bossmystrix.client.bossfx;

/**
 * R86 client-only quality tiers. Gameplay never depends on this value.
 * The default is HIGH; it can be overridden with -Dbossmystrix.visuals=low|medium|high|ultra.
 */
public enum BossVisualQuality {
    LOW(8, 28, 96.0, 0.55f, 0),
    MEDIUM(16, 56, 144.0, 0.75f, 1),
    HIGH(28, 96, 208.0, 1.00f, 2),
    ULTRA(44, 144, 280.0, 1.18f, 3);

    public final int maxLights;
    public final int maxWorldEffects;
    public final double maxDistance;
    public final float geometryScale;
    public final int lightDetail;

    BossVisualQuality(int maxLights, int maxWorldEffects, double maxDistance, float geometryScale, int lightDetail) {
        this.maxLights = maxLights;
        this.maxWorldEffects = maxWorldEffects;
        this.maxDistance = maxDistance;
        this.geometryScale = geometryScale;
        this.lightDetail = lightDetail;
    }

    public static BossVisualQuality fromProperty() {
        String raw = System.getProperty("bossmystrix.visuals", "high").trim().toLowerCase();
        return switch (raw) {
            case "low", "lite" -> LOW;
            case "medium", "med" -> MEDIUM;
            case "ultra", "max" -> ULTRA;
            default -> HIGH;
        };
    }
}
