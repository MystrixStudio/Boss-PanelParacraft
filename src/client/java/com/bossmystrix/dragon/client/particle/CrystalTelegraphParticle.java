package com.bossmystrix.dragon.client.particle;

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
 * Full-bright ground-plane Crystal warning ring. The ring is deliberately simple and readable:
 * violet = danger, cyan = safe, pink = line/wall, magenta = mine, white-violet = overcharged.
 */
public final class CrystalTelegraphParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final Quaternionf HORIZONTAL = new Quaternionf().rotationX((float)Math.toRadians(90.0));
    private final float baseSize;
    private final int style;

    private CrystalTelegraphParticle(ClientLevel level, double x, double y, double z,
                                     double radiusArg, double styleArg, double lifetimeArg,
                                     SpriteSet sprites) {
        super(level, x, y + 0.055, z, 0.0, 0.0, 0.0);
        this.baseSize = Math.max(0.55f, (float)Math.abs(radiusArg));
        this.quadSize = this.baseSize;
        this.style = Mth.clamp((int)Math.round(styleArg), 0, 4);
        this.lifetime = Mth.clamp((int)Math.round(Math.abs(lifetimeArg)), 5, 200);
        this.hasPhysics = false;
        this.setParticleSpeed(0.0, 0.0, 0.0);
        this.setSprite(sprites.get(0, 1));
        applyStyle();
    }

    private void applyStyle() {
        switch (style) {
            case 1 -> { rCol = 0.18f; gCol = 0.92f; bCol = 1.0f; }
            case 2 -> { rCol = 1.0f; gCol = 0.24f; bCol = 0.86f; }
            case 3 -> { rCol = 0.88f; gCol = 0.10f; bCol = 1.0f; }
            case 4 -> { rCol = 0.98f; gCol = 0.72f; bCol = 1.0f; }
            default -> { rCol = 0.62f; gCol = 0.08f; bCol = 1.0f; }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        float t = age / (float)Math.max(1, lifetime);
        float pulse = 1.0f + 0.075f * Mth.sin(age * (style == 4 ? 1.15f : 0.72f));
        this.quadSize = baseSize * pulse;
        float fadeIn = Mth.clamp(age / 4.0f, 0.0f, 1.0f);
        float urgency = Mth.clamp((t - 0.55f) / 0.45f, 0.0f, 1.0f);
        float blink = urgency > 0.0f ? (0.72f + 0.28f * Math.abs(Mth.sin(age * (0.5f + urgency * 0.9f)))) : 1.0f;
        this.alpha = Mth.clamp(fadeIn * (1.0f - Math.max(0.0f, t - 0.92f) / 0.08f) * blink, 0.0f, 0.92f);
    }

    @Override
    public void render(VertexConsumer consumer, Camera camera, float partialTick) {
        Vec3 cameraPos = camera.getPosition();
        float px = (float)(Mth.lerp(partialTick, xo, x) - cameraPos.x);
        float py = (float)(Mth.lerp(partialTick, yo, y) - cameraPos.y);
        float pz = (float)(Mth.lerp(partialTick, zo, z) - cameraPos.z);
        float size = getQuadSize(partialTick);
        Vector3f[] top = makeQuad(px, py + 0.008f, pz, size);
        Vector3f[] bottom = makeQuad(px, py - 0.008f, pz, size);
        float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
        int light = getLightColor(partialTick);
        vertex(consumer, top[0], u1, v1, light); vertex(consumer, top[1], u1, v0, light);
        vertex(consumer, top[2], u0, v0, light); vertex(consumer, top[3], u0, v1, light);
        vertex(consumer, bottom[3], u0, v1, light); vertex(consumer, bottom[2], u0, v0, light);
        vertex(consumer, bottom[1], u1, v0, light); vertex(consumer, bottom[0], u1, v1, light);
    }

    private Vector3f[] makeQuad(float px, float py, float pz, float size) {
        Vector3f[] corners = {
            new Vector3f(-1, -1, 0), new Vector3f(-1, 1, 0),
            new Vector3f(1, 1, 0), new Vector3f(1, -1, 0)
        };
        for (Vector3f corner : corners) corner.rotate(HORIZONTAL).mul(size).add(px, py, pz);
        return corners;
    }

    private void vertex(VertexConsumer consumer, Vector3f pos, float u, float v, int light) {
        consumer.addVertex(pos.x(), pos.y(), pos.z()).setUv(u, v)
            .setColor(rCol, gCol, bCol, alpha).setLight(light);
    }

    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    @Override protected int getLightColor(float partialTick) { return FULL_BRIGHT; }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Provider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new CrystalTelegraphParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites);
        }
    }
}
