package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.util.HydraScale;

/**
 * Runtime hurtboxes reconstructed from the original ModelEngine ob_* helper rig.
 *
 * Minecraft entity boxes are axis-aligned and use one horizontal width for both X and Z, while
 * ModelEngine used oriented rectangular boxes. R13 therefore represents the 56x68x135 px torso
 * helper as three compact boxes along its long axis. The centers follow the animated ob_torso
 * transform, producing a much tighter approximation than the old 5.3125-block owner cube.
 *
 * Damage remains 1.0x because the source pack did not define per-part damage modifiers.
 */
public enum HydraPartType {
    // Original ob_torso = 56 x 68 x 135 px = 3.5 x 4.25 x 8.4375 blocks.
    // Three 3.5-wide proxies preserve the exact cross-section while following the long body axis.
    BODY_FRONT(-1, 0, 3.50f, 4.25f),
    BODY_MIDDLE(-1, 1, 3.50f, 4.25f),
    BODY_REAR(-1, 2, 3.50f, 4.25f),

    H1_NECK_7(1, 0, 2.40f, 1.75f), H1_NECK_5(1, 1, 2.40f, 1.75f), H1_NECK_2(1, 2, 2.40f, 1.75f), H1_HEAD(1, 3, 2.20f, 1.90f),
    H2_NECK_7(2, 0, 2.40f, 1.75f), H2_NECK_5(2, 1, 2.40f, 1.75f), H2_NECK_2(2, 2, 2.40f, 1.75f), H2_HEAD(2, 3, 2.20f, 1.90f),
    H3_NECK_7(3, 0, 2.40f, 1.75f), H3_NECK_5(3, 1, 2.40f, 1.75f), H3_NECK_2(3, 2, 2.40f, 1.75f), H3_HEAD(3, 3, 2.20f, 1.90f),
    H4_NECK_7(4, 0, 2.40f, 1.75f), H4_NECK_5(4, 1, 2.40f, 1.75f), H4_NECK_2(4, 2, 2.40f, 1.75f), H4_HEAD(4, 3, 2.20f, 1.90f),
    H5_NECK_7(5, 0, 2.40f, 1.75f), H5_NECK_5(5, 1, 2.40f, 1.75f), H5_NECK_2(5, 2, 2.40f, 1.75f), H5_HEAD(5, 3, 2.20f, 1.90f),

    TAIL_2(0, 0, 2.20f, 2.35f), TAIL_3(0, 1, 2.10f, 2.35f), TAIL_4(0, 2, 2.05f, 2.35f),
    TAIL_5(0, 3, 2.00f, 2.35f), TAIL_6(0, 4, 1.90f, 1.95f), TAIL_7(0, 5, 1.80f, 1.82f);

    /** -1=body, 0=tail, 1..5=head chain. */
    private final int head;
    private final int segment;
    private final float width;
    private final float height;

    HydraPartType(int head, int segment, float width, float height) {
        this.head = head;
        this.segment = segment;
        this.width = width;
        this.height = height;
    }

    public int id() { return ordinal(); }
    public int head() { return head; }
    public int segment() { return segment; }
    public float width() { return HydraScale.distance(width); }
    public float height() { return HydraScale.distance(height); }
    public boolean isBody() { return head < 0; }
    public boolean isTail() { return head == 0; }
    public boolean isHeadPart() { return head > 0; }
    public boolean isHeadBox() { return head > 0 && segment == 3; }
    public boolean isNeckBox() { return head > 0 && segment < 3; }
    public float damageMultiplier() { return 1.0f; }

    public String debugName() {
        if (isBody()) {
            String section = switch (segment) { case 0 -> "front"; case 1 -> "middle"; default -> "rear"; };
            return "BODY ob_torso/" + section;
        }
        if (isTail()) return "TAIL ob_tail_" + (segment + 2);
        if (isHeadBox()) return "HEAD " + head + " ob_head_head_" + head;
        int neck = switch (segment) { case 0 -> 7; case 1 -> 5; default -> 2; };
        return "HEAD " + head + " ob_neck_" + neck + "_head_" + head;
    }

    public static HydraPartType byId(int id) {
        HydraPartType[] values = values();
        return id >= 0 && id < values.length ? values[id] : H1_HEAD;
    }
}
