package com.bossmystrix.dragon.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;

public enum DragonKind {
    CRYSTAL("Crystal Dragon", BossEvent.BossBarColor.PURPLE, 0.78, 2_000_000.0, 38.0),
    THUNDER("Thunder Dragon", BossEvent.BossBarColor.BLUE, 1.05, 2_000_000.0, 15.0);

    private final String displayName;
    private final BossEvent.BossBarColor bossBarColor;
    private final double flightSpeed;
    private final double maxHealth;
    private final double attackDamage;

    DragonKind(String displayName, BossEvent.BossBarColor bossBarColor, double flightSpeed, double maxHealth, double attackDamage) {
        this.displayName = displayName;
        this.bossBarColor = bossBarColor;
        this.flightSpeed = flightSpeed;
        this.maxHealth = maxHealth;
        this.attackDamage = attackDamage;
    }

    public String displayName() { return displayName; }
    public Component displayComponent() { return Component.literal(displayName); }
    public BossEvent.BossBarColor bossBarColor() { return bossBarColor; }
    public double flightSpeed() { return flightSpeed; }
    public double maxHealth() { return maxHealth; }
    public double attackDamage() { return attackDamage; }
}
