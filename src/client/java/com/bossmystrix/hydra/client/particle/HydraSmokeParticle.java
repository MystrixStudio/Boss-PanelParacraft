package com.bossmystrix.hydra.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * Purple mushroom-cloud smoke adapted from Explosive Enhancement 1.3.2.
 * xSpeed/zSpeed encode plume size/direction; ySpeed is the launch velocity.
 */
public final class HydraSmokeParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private final SpriteSet sprites;

    private HydraSmokeParticle(ClientLevel level, double x, double y, double z,
                               double xSpeed, double ySpeed, double zSpeed,
                               SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.friction = 0.60f;
        this.lifetime = this.random.nextInt(35) + 1;

        double sizePower;
        if (approximatelyZero(zSpeed)) {
            sizePower = Math.abs(xSpeed);
            this.xd = 0.0;
            this.zd = 0.0;
        } else if (approximatelyDirection(xSpeed)) {
            sizePower = Math.abs(zSpeed);
            this.xd = xSpeed * zSpeed * 0.50;
            this.zd = 0.0;
        } else if (approximatelyDirection(zSpeed)) {
            sizePower = Math.abs(xSpeed);
            this.xd = 0.0;
            this.zd = zSpeed * xSpeed * 0.50;
        } else {
            sizePower = Math.max(Math.abs(xSpeed), Math.abs(zSpeed));
            this.xd = xSpeed * 0.08;
            this.zd = zSpeed * 0.08;
        }

        sizePower = Math.max(0.75, sizePower);
        this.quadSize = (float)(sizePower * 0.25);
        this.lifetime += (int)(sizePower * (this.random.nextInt(20) + 3));
        this.yd = ySpeed / 1.85;
        this.gravity = 0.000003f;
        this.hasPhysics = true;
        this.setSpriteFromAge(sprites);
    }

    private static boolean approximatelyZero(double value) {
        return Math.abs(value) < 0.0001;
    }

    private static boolean approximatelyDirection(double value) {
        return Math.abs(Math.abs(value) - 0.15) < 0.0001;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        this.setSpriteFromAge(this.sprites);
        if (this.age == 12) {
            this.xd = 0.0;
            this.yd = 0.05;
            this.zd = 0.0;
        }

        this.move(this.xd, this.yd, this.zd);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        // Purple smoke is deliberately emissive for the boss attack so it remains readable
        // during storms/night without relying on the ambient light at each ring sample.
        return FULL_BRIGHT;
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new HydraSmokeParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, this.sprites);
        }
    }
}
