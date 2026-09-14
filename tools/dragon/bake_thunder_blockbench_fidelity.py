#!/usr/bin/env python3
"""R83: bake Thunder's Bedrock/Molang animation curves into numeric keyframes.

Blockbench's Bedrock animator evaluates degree-based math + timeline variables itself.
GeckoLib accepts Molang too, but the imported file used an authored `v.delay_fly=120`
phase and custom anim_time_update speeds.  Baking removes evaluator drift: game receives
only concrete vectors sampled at 60 Hz.
"""
from __future__ import annotations
import json, math as pymath, re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PATH = ROOT / "src/main/resources/assets/bossmystrix/animations/entity/thunder_3.animation.json"
FPS = 60
FLY_DERIVED = {
    "fly", "fly_up_composite", "fly_down_composite", "dive_composite",
    "fly_attack_start", "fly_attack_hold", "fly_attack_stop", "fly_projectile_fly",
}

class MolangMath:
    @staticmethod
    def sin(v): return pymath.sin(pymath.radians(v))
    @staticmethod
    def cos(v): return pymath.cos(pymath.radians(v))
    @staticmethod
    def atan(v): return pymath.degrees(pymath.atan(v))
    @staticmethod
    def abs(v): return abs(v)

math = MolangMath()

def eval_expr(expr, t):
    if not isinstance(expr, str):
        return expr
    text = expr.replace("q.anim_time", f"({t:.10f})")
    # Only the authored operators/functions are permitted.
    if re.search(r"[^0-9A-Za-z_().+\-*/\s]", text):
        raise ValueError(f"Unsupported Molang token: {expr}")
    value = eval(text, {"__builtins__": {}}, {"math": math})
    if not pymath.isfinite(float(value)):
        raise ValueError(f"Non-finite Molang result: {expr} @ {t}")
    v = round(float(value), 5)
    return 0 if abs(v) < 0.000005 else v

def vector_has_dynamic(v):
    return isinstance(v, list) and any(isinstance(x, str) and "q.anim_time" in x for x in v)

def bake_channel(channel, duration):
    # Procedural channel: sample at 60 FPS and let GeckoLib interpolate numerically.
    if isinstance(channel, dict) and isinstance(channel.get("vector"), list) and vector_has_dynamic(channel["vector"]):
        frames = {}
        count = max(1, round(duration * FPS))
        for i in range(count + 1):
            t = min(duration, i / FPS)
            key = f"{t:.5f}".rstrip("0").rstrip(".")
            if key == "": key = "0"
            frames[key] = {"vector": [eval_expr(x, t) for x in channel["vector"]]}
        return frames

    # Existing authored keyframes may themselves contain expressions. Evaluate at their timestamp.
    if isinstance(channel, dict) and "vector" not in channel:
        out = {}
        for k, frame in channel.items():
            try: t = float(k)
            except (TypeError, ValueError):
                out[k] = frame
                continue
            if isinstance(frame, dict):
                fr = dict(frame)
                if isinstance(fr.get("vector"), list):
                    fr["vector"] = [eval_expr(x, t) for x in fr["vector"]]
                for edge in ("pre", "post"):
                    if isinstance(fr.get(edge), list):
                        fr[edge] = [eval_expr(x, t) for x in fr[edge]]
                out[k] = fr
            elif isinstance(frame, list):
                out[k] = [eval_expr(x, t) for x in frame]
            else:
                out[k] = frame
        return out
    return channel

def main():
    data = json.loads(PATH.read_text(encoding="utf-8"))
    anims = data["animations"]

    # Restore the exact authored Blockbench fly timeline phase before baking.
    # R82 had flattened `v.delay_fly` to 0; original dragon.zip sets it to 120 at t=0.
    for name in FLY_DERIVED:
        anim = anims.get(name)
        if not anim: continue
        text = json.dumps(anim)
        text = re.sub(r"0\.0\s*\+\s*q\.anim_time", "120+q.anim_time", text)
        anims[name] = json.loads(text)

    for name, anim in anims.items():
        serialized = json.dumps(anim)
        if "q.anim_time" not in serialized:
            continue
        duration = anim.get("animation_length")
        if duration is None:
            duration = 4.0 if name == "sleep_hold" else 1.0
            anim["animation_length"] = duration
        duration = float(duration)
        bones = anim.get("bones", {})
        for bone, channels in bones.items():
            if not isinstance(channels, dict): continue
            for channel_name in list(channels):
                channels[channel_name] = bake_channel(channels[channel_name], duration)

    out = json.dumps(data, indent=2, ensure_ascii=False)
    leftovers = [x for x in ("q.anim_time", "q.delta_time", "v.delay_fly", "math.sin", "math.cos", "math.atan", "math.abs") if x in out]
    if leftovers:
        raise SystemExit(f"Unbaked Molang remains: {leftovers}")
    PATH.write_text(out + "\n", encoding="utf-8")
    print(f"Baked Thunder animation curves at {FPS} FPS -> {PATH}")
    print(f"Animation clips: {len(anims)} | dynamic Molang left: 0")

if __name__ == "__main__":
    main()
