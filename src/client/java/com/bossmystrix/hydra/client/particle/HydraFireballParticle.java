package com.bossmystrix.hydra.client.particle;

import com.bossmystrix.hydra.registry.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Large animated purple fireball volume adapted from Explosive Enhancement 1.3.2. */
public final class HydraFireballParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private final SpriteSet sprites;

    private HydraFireballParticle(ClientLevel level, double x, double y, double z,
                                  double scaleArg, double ignoredY, double ignoredZ,
                                  SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.quadSize = Math.max(0.55f, (float)Math.abs(scaleArg));
        this.lifetime = 9 + (int)Math.floor(this.quadSize / 5.0f);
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

        if (this.age >= (int)Math.floor(this.lifetime * 0.65)) {
            int sparkCount = this.quadSize >= 6.0f ? 3 : 2;
            for (int i = 0; i < sparkCount; i++) {
                double radius = this.quadSize * (0.10 + this.random.nextDouble() * 0.18);
                double angle = this.random.nextDouble() * Math.PI * 2.0;
                this.level.addAlwaysVisibleParticle(
                    ModParticles.HYDRA_SPARK,
                    true,
                    this.x + Math.cos(angle) * radius,
                    this.y + (this.random.nextDouble() - 0.20) * this.quadSize * 0.18,
                    this.z + Math.sin(angle) * radius,
                    this.quadSize,
                    0.0,
                    0.0
                );
            }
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
            return new HydraFireballParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, this.sprites);
        }
    }
}
