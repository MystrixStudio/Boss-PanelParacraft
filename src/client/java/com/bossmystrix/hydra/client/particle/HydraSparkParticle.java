package com.bossmystrix.hydra.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Short, emissive lavender spark adapted from Explosive Enhancement's spark particle. */
public final class HydraSparkParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final float BASE_SIZE = 5.3f;
    private final SpriteSet sprites;

    private HydraSparkParticle(ClientLevel level, double x, double y, double z,
                               double scaleArg, double ignoredY, double ignoredZ,
                               SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        double encodedScale = Math.abs(scaleArg);
        this.lifetime = 5 + (int)Math.floor(encodedScale / 5.0);
        this.quadSize = encodedScale <= 0.001
            ? BASE_SIZE
            : BASE_SIZE * (float)encodedScale * 0.25f;
        this.quadSize = Math.min(this.quadSize, 8.5f);
        this.alpha = 0.78f;
        this.hasPhysics = false;
        this.setParticleSpeed(0.0, 0.0, 0.0);
        this.setSpriteFromAge(sprites);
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
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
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
            return new HydraSparkParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, this.sprites);
        }
    }
}
