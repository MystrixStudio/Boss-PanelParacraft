package com.bossmystrix.hydra.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Purple ground-plane blast wave adapted from Explosive Enhancement's BlastWaveParticle.
 * The first particle speed component is deliberately used as visual scale, matching the
 * original 1.3.2 protocol used by that mod's explosion handler.
 */
public final class HydraBlastWaveParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final Quaternionf HORIZONTAL = new Quaternionf().rotationX((float)Math.toRadians(90.0));

    private final SpriteSet sprites;

    private HydraBlastWaveParticle(ClientLevel level, double x, double y, double z,
                                   double scaleArg, double ignoredY, double ignoredZ,
                                   SpriteSet sprites) {
        super(level, x, y + 0.50, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.quadSize = Math.max(0.45f, (float)Math.abs(scaleArg));
        this.lifetime = 15 + (int)Math.floor(this.quadSize / 5.0f);
        this.hasPhysics = false;
        this.setParticleSpeed(0.0, 0.0, 0.0);
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.removed) {
            this.setSpriteFromAge(this.sprites);
        }
    }

    @Override
    public void render(VertexConsumer consumer, Camera camera, float partialTick) {
        Vec3 cameraPos = camera.getPosition();
        float px = (float)(Mth.lerp(partialTick, this.xo, this.x) - cameraPos.x);
        float py = (float)(Mth.lerp(partialTick, this.yo, this.y) - cameraPos.y);
        float pz = (float)(Mth.lerp(partialTick, this.zo, this.z) - cameraPos.z);
        float size = this.getQuadSize(partialTick);

        Vector3f[] top = makeQuad(px, py + 0.012f, pz, size);
        Vector3f[] bottom = makeQuad(px, py - 0.012f, pz, size);

        float u0 = this.getU0();
        float u1 = this.getU1();
        float v0 = this.getV0();
        float v1 = this.getV1();
        int light = this.getLightColor(partialTick);

        // Top face.
        vertex(consumer, top[0], u1, v1, light);
        vertex(consumer, top[1], u1, v0, light);
        vertex(consumer, top[2], u0, v0, light);
        vertex(consumer, top[3], u0, v1, light);

        // Reverse winding for visibility from below/slopes.
        vertex(consumer, bottom[3], u0, v1, light);
        vertex(consumer, bottom[2], u0, v0, light);
        vertex(consumer, bottom[1], u1, v0, light);
        vertex(consumer, bottom[0], u1, v1, light);
    }

    private Vector3f[] makeQuad(float px, float py, float pz, float size) {
        Vector3f[] corners = {
            new Vector3f(-1.0f, -1.0f, 0.0f),
            new Vector3f(-1.0f,  1.0f, 0.0f),
            new Vector3f( 1.0f,  1.0f, 0.0f),
            new Vector3f( 1.0f, -1.0f, 0.0f)
        };

        for (Vector3f corner : corners) {
            corner.rotate(HORIZONTAL).mul(size).add(px, py, pz);
        }
        return corners;
    }

    private void vertex(VertexConsumer consumer, Vector3f pos, float u, float v, int light) {
        consumer.addVertex(pos.x(), pos.y(), pos.z())
            .setUv(u, v)
            .setColor(this.rCol, this.gCol, this.bCol, this.alpha)
            .setLight(light);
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
            return new HydraBlastWaveParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, this.sprites);
        }
    }
}
