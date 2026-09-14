package com.bossmystrix.client.bossfx;

/** Visual identity shared by all client-only boss lighting/VFX systems. */
public enum BossVisualProfile {
    HYDRA(0.68f, 0.035f, 0.92f, 0.11f, 0.72f, 1.00f, 0.86f, 0.08f, 0.34f),
    CRYSTAL(0.10f, 0.78f, 1.00f, 0.80f, 0.96f, 1.00f, 0.58f, 0.18f, 1.00f),
    THUNDER(0.68f, 0.045f, 1.00f, 0.015f, 0.56f, 1.00f, 0.90f, 0.90f, 1.00f);

    public final float primaryR, primaryG, primaryB;
    public final float secondaryR, secondaryG, secondaryB;
    public final float coreR, coreG, coreB;

    BossVisualProfile(float primaryR, float primaryG, float primaryB,
                      float secondaryR, float secondaryG, float secondaryB,
                      float coreR, float coreG, float coreB) {
        this.primaryR = primaryR;
        this.primaryG = primaryG;
        this.primaryB = primaryB;
        this.secondaryR = secondaryR;
        this.secondaryG = secondaryG;
        this.secondaryB = secondaryB;
        this.coreR = coreR;
        this.coreG = coreG;
        this.coreB = coreB;
    }

    public int shaderId() {
        return ordinal();
    }
}
