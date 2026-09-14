package com.bossmystrix.hydra.generated;

import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyPassive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyTurnLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyTurnRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyStompLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyStompRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyTailLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyLeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyLeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataBodyHeadBreak;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead1Passive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead1Bite;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead2Passive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead2Bite;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead3Passive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead3Bite;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead4Passive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead4Bite;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead5Passive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead5Bite;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead1Flame;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead4Flame;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead1LeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead1LeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead2LeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead2LeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead3LeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead3LeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead4LeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead4LeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead5LeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataHead5LeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataTailPassive;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataTailLeapLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataTailLeapRight;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataTailLeft;
import com.bossmystrix.hydra.generated.multipart.GeneratedMultipartDataTailRight;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** AUTO-GENERATED from the original ModelEngine ob_* helper bones. R13 multipart hurtbox facade. */
public final class GeneratedMultipartHitboxes {
    public static final int BODY_PASSIVE_MOTION = 0;
    public static final int BODY_TURN_LEFT_MOTION = 1;
    public static final int BODY_TURN_RIGHT_MOTION = 2;
    public static final int BODY_STOMP_LEFT_MOTION = 3;
    public static final int BODY_STOMP_RIGHT_MOTION = 4;
    public static final int BODY_TAIL_LEFT_MOTION = 5;
    public static final int BODY_LEAP_LEFT_MOTION = 6;
    public static final int BODY_LEAP_RIGHT_MOTION = 7;
    public static final int BODY_HEAD_BREAK_MOTION = 8;
    public static final int MOTION_PASSIVE = 0;
    public static final int MOTION_BITE = 1;
    public static final int MOTION_FLAME = 2;
    public static final int MOTION_LEAP_LEFT = 3;
    public static final int MOTION_LEAP_RIGHT = 4;
    public static final int TAIL_PASSIVE_MOTION = 0;
    public static final int TAIL_LEFT_MOTION = 1;
    public static final int TAIL_RIGHT_MOTION = 2;
    public static final int TAIL_LEAP_LEFT_MOTION = 3;
    public static final int TAIL_LEAP_RIGHT_MOTION = 4;

    private static final double[][][] BODY_PASSIVE = GeneratedMultipartDataBodyPassive.FRAMES;
    private static final double[][][] BODY_TURN_LEFT = GeneratedMultipartDataBodyTurnLeft.FRAMES;
    private static final double[][][] BODY_TURN_RIGHT = GeneratedMultipartDataBodyTurnRight.FRAMES;
    private static final double[][][] BODY_STOMP_LEFT = GeneratedMultipartDataBodyStompLeft.FRAMES;
    private static final double[][][] BODY_STOMP_RIGHT = GeneratedMultipartDataBodyStompRight.FRAMES;
    private static final double[][][] BODY_TAIL_LEFT = GeneratedMultipartDataBodyTailLeft.FRAMES;
    private static final double[][][] BODY_LEAP_LEFT = GeneratedMultipartDataBodyLeapLeft.FRAMES;
    private static final double[][][] BODY_LEAP_RIGHT = GeneratedMultipartDataBodyLeapRight.FRAMES;
    private static final double[][][] BODY_HEAD_BREAK = GeneratedMultipartDataBodyHeadBreak.FRAMES;
    private static final double[][][] HEAD_1_PASSIVE = GeneratedMultipartDataHead1Passive.FRAMES;
    private static final double[][][] HEAD_1_BITE = GeneratedMultipartDataHead1Bite.FRAMES;
    private static final double[][][] HEAD_2_PASSIVE = GeneratedMultipartDataHead2Passive.FRAMES;
    private static final double[][][] HEAD_2_BITE = GeneratedMultipartDataHead2Bite.FRAMES;
    private static final double[][][] HEAD_3_PASSIVE = GeneratedMultipartDataHead3Passive.FRAMES;
    private static final double[][][] HEAD_3_BITE = GeneratedMultipartDataHead3Bite.FRAMES;
    private static final double[][][] HEAD_4_PASSIVE = GeneratedMultipartDataHead4Passive.FRAMES;
    private static final double[][][] HEAD_4_BITE = GeneratedMultipartDataHead4Bite.FRAMES;
    private static final double[][][] HEAD_5_PASSIVE = GeneratedMultipartDataHead5Passive.FRAMES;
    private static final double[][][] HEAD_5_BITE = GeneratedMultipartDataHead5Bite.FRAMES;
    private static final double[][][] HEAD_1_FLAME = GeneratedMultipartDataHead1Flame.FRAMES;
    private static final double[][][] HEAD_4_FLAME = GeneratedMultipartDataHead4Flame.FRAMES;
    private static final double[][][] HEAD_1_LEAP_LEFT = GeneratedMultipartDataHead1LeapLeft.FRAMES;
    private static final double[][][] HEAD_1_LEAP_RIGHT = GeneratedMultipartDataHead1LeapRight.FRAMES;
    private static final double[][][] HEAD_2_LEAP_LEFT = GeneratedMultipartDataHead2LeapLeft.FRAMES;
    private static final double[][][] HEAD_2_LEAP_RIGHT = GeneratedMultipartDataHead2LeapRight.FRAMES;
    private static final double[][][] HEAD_3_LEAP_LEFT = GeneratedMultipartDataHead3LeapLeft.FRAMES;
    private static final double[][][] HEAD_3_LEAP_RIGHT = GeneratedMultipartDataHead3LeapRight.FRAMES;
    private static final double[][][] HEAD_4_LEAP_LEFT = GeneratedMultipartDataHead4LeapLeft.FRAMES;
    private static final double[][][] HEAD_4_LEAP_RIGHT = GeneratedMultipartDataHead4LeapRight.FRAMES;
    private static final double[][][] HEAD_5_LEAP_LEFT = GeneratedMultipartDataHead5LeapLeft.FRAMES;
    private static final double[][][] HEAD_5_LEAP_RIGHT = GeneratedMultipartDataHead5LeapRight.FRAMES;
    private static final double[][][] TAIL_PASSIVE = GeneratedMultipartDataTailPassive.FRAMES;
    private static final double[][][] TAIL_LEAP_LEFT = GeneratedMultipartDataTailLeapLeft.FRAMES;
    private static final double[][][] TAIL_LEAP_RIGHT = GeneratedMultipartDataTailLeapRight.FRAMES;
    private static final double[][][] TAIL_LEFT = GeneratedMultipartDataTailLeft.FRAMES;
    private static final double[][][] TAIL_RIGHT = GeneratedMultipartDataTailRight.FRAMES;

    /** segment: 0=front, 1=middle, 2=rear thirds of the original ob_torso helper. */
    public static Vec3 body(int segment, int passiveTick, int motion, int actionTick) {
        segment = Mth.clamp(segment, 0, 2);
        double[][][] frames = switch (motion) {
            case BODY_TURN_LEFT_MOTION -> BODY_TURN_LEFT;
            case BODY_TURN_RIGHT_MOTION -> BODY_TURN_RIGHT;
            case BODY_STOMP_LEFT_MOTION -> BODY_STOMP_LEFT;
            case BODY_STOMP_RIGHT_MOTION -> BODY_STOMP_RIGHT;
            case BODY_TAIL_LEFT_MOTION -> BODY_TAIL_LEFT;
            case BODY_LEAP_LEFT_MOTION -> BODY_LEAP_LEFT;
            case BODY_LEAP_RIGHT_MOTION -> BODY_LEAP_RIGHT;
            case BODY_HEAD_BREAK_MOTION -> BODY_HEAD_BREAK;
            default -> null;
        };
        if (frames != null) {
            // Turn is a looping controller state without a combat action timer; use the global tick phase.
            int frame = (motion == BODY_TURN_LEFT_MOTION || motion == BODY_TURN_RIGHT_MOTION)
                ? Math.floorMod(passiveTick, frames.length)
                : Mth.clamp(actionTick, 0, frames.length - 1);
            return v(frames[frame][segment]);
        }
        return v(BODY_PASSIVE[Math.floorMod(passiveTick, 80)][segment]);
    }

    /** segment: 0=neck7, 1=neck5, 2=neck2, 3=head. */
    public static Vec3 head(int head, int segment, int passiveTick, int motion, int actionTick) {
        segment = Mth.clamp(segment, 0, 3);
        int p = Math.floorMod(passiveTick, 80);
        if (motion == MOTION_BITE) {
            double[][][] frames = switch (head) {
                case 1 -> HEAD_1_BITE; case 2 -> HEAD_2_BITE; case 3 -> HEAD_3_BITE;
                case 4 -> HEAD_4_BITE; case 5 -> HEAD_5_BITE; default -> null;
            };
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }
        if (motion == MOTION_FLAME) {
            double[][][] frames = head == 1 ? HEAD_1_FLAME : head == 4 ? HEAD_4_FLAME : null;
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }
        if (motion == MOTION_LEAP_LEFT || motion == MOTION_LEAP_RIGHT) {
            double[][][] frames = switch (head) {
                case 1 -> motion == MOTION_LEAP_LEFT ? HEAD_1_LEAP_LEFT : HEAD_1_LEAP_RIGHT;
                case 2 -> motion == MOTION_LEAP_LEFT ? HEAD_2_LEAP_LEFT : HEAD_2_LEAP_RIGHT;
                case 3 -> motion == MOTION_LEAP_LEFT ? HEAD_3_LEAP_LEFT : HEAD_3_LEAP_RIGHT;
                case 4 -> motion == MOTION_LEAP_LEFT ? HEAD_4_LEAP_LEFT : HEAD_4_LEAP_RIGHT;
                case 5 -> motion == MOTION_LEAP_LEFT ? HEAD_5_LEAP_LEFT : HEAD_5_LEAP_RIGHT;
                default -> null;
            };
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }
        double[][][] passive = switch (head) {
            case 1 -> HEAD_1_PASSIVE; case 2 -> HEAD_2_PASSIVE; case 3 -> HEAD_3_PASSIVE;
            case 4 -> HEAD_4_PASSIVE; case 5 -> HEAD_5_PASSIVE; default -> HEAD_1_PASSIVE;
        };
        return v(passive[p][segment]);
    }

    /** segment: 0..5 maps ob_tail_2..ob_tail_7. */
    public static Vec3 tail(int segment, int passiveTick, int motion, int actionTick) {
        segment = Mth.clamp(segment, 0, 5);
        if (motion == TAIL_LEFT_MOTION)
            return v(TAIL_LEFT[Mth.clamp(actionTick, 0, TAIL_LEFT.length - 1)][segment]);
        if (motion == TAIL_RIGHT_MOTION)
            return v(TAIL_RIGHT[Mth.clamp(actionTick, 0, TAIL_RIGHT.length - 1)][segment]);
        if (motion == TAIL_LEAP_LEFT_MOTION)
            return v(TAIL_LEAP_LEFT[Mth.clamp(actionTick, 0, TAIL_LEAP_LEFT.length - 1)][segment]);
        if (motion == TAIL_LEAP_RIGHT_MOTION)
            return v(TAIL_LEAP_RIGHT[Mth.clamp(actionTick, 0, TAIL_LEAP_RIGHT.length - 1)][segment]);
        return v(TAIL_PASSIVE[Math.floorMod(passiveTick, 80)][segment]);
    }

    public static String headBoneName(int head, int segment) {
        return switch (Mth.clamp(segment,0,3)) {
            case 0 -> "ob_neck_7_head_" + head; case 1 -> "ob_neck_5_head_" + head;
            case 2 -> "ob_neck_2_head_" + head; default -> "ob_head_head_" + head;
        };
    }
    public static String tailBoneName(int segment) { return "ob_tail_" + (Mth.clamp(segment,0,5) + 2); }

    private static Vec3 v(double[] a) { return new Vec3(a[0],a[1],a[2]); }
    private GeneratedMultipartHitboxes() {}
}
