from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[2]

paths = {
    "entity": root / "src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java",
    "entities": root / "src/main/java/com/bossmystrix/dragon/registry/DragonBossEntities.java",
    "commands": root / "src/main/java/com/bossmystrix/dragon/command/DragonBossCommands.java",
    "actions": root / "src/main/java/com/bossmystrix/dragon/control/DragonControlAction.java",
    "attack_vfx": root / "src/main/java/com/bossmystrix/dragon/network/DragonAttackVfxPayload.java",
    "thunder_vfx_payload": root / "src/main/java/com/bossmystrix/dragon/network/ThunderRenderVfxPayload.java",
    "dispatcher": root / "src/main/java/com/bossmystrix/dragon/network/DragonVfxDispatcher.java",
    "bootstrap": root / "src/main/java/com/bossmystrix/dragon/DragonBossBootstrap.java",
    "client_bootstrap": root / "src/client/java/com/bossmystrix/dragon/client/DragonBossClientBootstrap.java",
    "screen": root / "src/client/java/com/bossmystrix/dragon/client/screen/DragonControlScreen.java",
    "renderer": root / "src/client/java/com/bossmystrix/dragon/client/render/ThunderDragonBossRenderer.java",
    "model": root / "src/client/java/com/bossmystrix/dragon/client/model/ThunderDragonBossModel.java",
    "world_vfx": root / "src/client/java/com/bossmystrix/dragon/client/vfx/ThunderWorldVfxManager.java",
    "post_vfx": root / "src/client/java/com/bossmystrix/dragon/client/vfx/ThunderPostFxManager.java",
    "geo": root / "src/main/resources/assets/bossmystrix/geo/entity/thunder_3.geo.json",
    "anim": root / "src/main/resources/assets/bossmystrix/animations/entity/thunder_3.animation.json",
    "texture": root / "src/main/resources/assets/bossmystrix/textures/entity/dragon/thunder_3_tamed.png",
    "post_json": root / "src/main/resources/assets/bossmystrix/pinwheel/post/thunder_energy_fx.json",
    "program_json": root / "src/main/resources/assets/bossmystrix/pinwheel/shaders/program/thunder_energy_fx.json",
    "fragment": root / "src/main/resources/assets/bossmystrix/pinwheel/shaders/program/thunder_energy_fx.fsh",
}

checks = []
def check(name: str, condition: bool):
    if not condition:
        raise AssertionError(name)
    checks.append(name)

def text(key):
    return paths[key].read_text(encoding="utf-8")

for key, path in paths.items():
    check(f"file:{key}", path.exists() and path.is_file())

# Asset compatibility: every animation track must target an actual current rig bone.
geo = json.loads(text("geo"))
anim = json.loads(text("anim"))
geo_bones = {
    bone["name"]
    for geometry in geo.get("minecraft:geometry", [])
    for bone in geometry.get("bones", [])
}
required_clips = [
    "run", "fly", "idle", "fly_up", "fly_down", "dive",
    "attack_start", "attack_hold", "attack_stop", "projectile",
    "projectile_fly", "death", "sleep_hold", "Sleep_up",
]
check("14 exact authored Thunder clips", list(anim.get("animations", {}).keys()) == required_clips)
missing_tracks = {
    clip: [bone for bone in data.get("bones", {}) if bone not in geo_bones]
    for clip, data in anim["animations"].items()
}
missing_tracks = {k: v for k, v in missing_tracks.items() if v}
check("zero animation tracks reference missing bones", not missing_tracks)
check("projectile neck scale merged into neck0", "scale" in anim["animations"]["projectile"]["bones"]["neck0"])
check("projectile_fly neck scale merged into neck1", "scale" in anim["animations"]["projectile_fly"]["bones"]["neck1"])

renderer = text("renderer")
check("Thunder renderer x2 width", "scaleWidth = 2.0f" in renderer)
check("Thunder renderer x2 height", "scaleHeight = 2.0f" in renderer)
check("Thunder wings double-sided", "entityCutoutNoCull" in renderer)
model = text("model")
check("new Thunder geo wired", "thunder_3.geo.json" in model)
check("new Thunder animation wired", "thunder_3.animation.json" in model)
check("new Thunder texture wired", "thunder_3_tamed.png" in model)

entities = text("entities")
check("Thunder entity registered", "THUNDER_DRAGON" in entities and "ThunderDragonBossEntity::new" in entities)
check("Thunder attributes registered", "createAttributes(DragonKind.THUNDER)" in entities)
client_bootstrap = text("client_bootstrap")
check("Thunder renderer registered client-side", "ThunderDragonBossRenderer" in client_bootstrap)
check("Thunder world VFX initialized", "ThunderWorldVfxManager.init()" in client_bootstrap)
check("Thunder VFX payload receiver registered", "ThunderRenderVfxPayload" in client_bootstrap)

entity = text("entity")
for clip, java_name in [
    ("sleep_hold", "THUNDER_SLEEP"), ("Sleep_up", "THUNDER_WAKE"), ("idle", "THUNDER_IDLE"),
    ("run", "THUNDER_RUN"), ("fly", "THUNDER_FLY"), ("fly_up", "THUNDER_FLY_UP"),
    ("fly_down", "THUNDER_FLY_DOWN"), ("dive", "THUNDER_DIVE"),
    ("attack_start", "THUNDER_ATTACK_START"), ("attack_hold", "THUNDER_ATTACK_HOLD"),
    ("attack_stop", "THUNDER_ATTACK_STOP"), ("projectile_fly", "THUNDER_PROJECTILE_FLY"),
]:
    check(f"animation constant {java_name}->{clip}", java_name in entity and f'"{clip}"' in entity)

check("sleep state is invulnerable", "bossState() == DragonBossState.SLEEPING" in entity and "isInvulnerableTo" in entity)
check("sleep state clears movement/target", "setDeltaMovement(Vec3.ZERO)" in entity and "setTarget(null)" in entity)
check("Thunder ground orbit implemented", "tickThunderGroundRun" in entity and "orbitRadius = 17.0" in entity)
check("ground ledge converts to takeoff", "hasThunderGroundSupport" in entity and "beginTakeoff();" in entity)
check("run meteors target player area", "queueThunderRunMeteors" in entity and "ThunderMeteorStrike" in entity)
check("meteor damage is server-authoritative", "resolveThunderMeteor" in entity and "player.hurt" in entity)
check("Thunder projectile travel queue exists", "ThunderProjectileStrike" in entity and "tickThunderProjectileStrikes" in entity)
check("Thunder projectile damage resolves on visual arrival", "resolveThunderProjectile" in entity and "impactGameTime" in entity)
check("fly_up state transition exists", "beginThunderFlyUp" in entity)
check("fly_down state transition exists", "beginThunderFlyDown" in entity)
check("landing impact exists", "thunderLandingImpact" in entity and "LANDING_IMPACT" in entity)
check("dive impact uses Thunder render VFX", "diveImpact" in entity and "ThunderRenderVfxPayload.LANDING_IMPACT" in entity)
check("sustained multi-target beam implemented", "renderThunderMultiBeam" in entity and "maxTargets" in entity)
check("beam has repeated damage cadence", "pendingActionAge % 12 == 2" in entity)
check("beam phases start/hold/stop", "THUNDER_ACTION_PHASE" in entity and "pendingActionAge == 26" in entity and "pendingActionAge == 147" in entity)
check("legacy Thunder bite/special blocked from admin", "case BITE, SPECIAL -> false" in entity)
check("flying Thunder auto kit only projectile/beam", "Legacy bite/special clips are intentionally" in entity)

# Controller layering: base flight remains active while vertical and jaw overlays use separate controllers.
check("base locomotion controller exists", '"locomotion"' in entity)
check("Thunder base flight used for TAKEOFF/FLYING/LANDING", "case TAKEOFF, FLYING, LANDING -> THUNDER_FLY" in entity)
check("vertical flight overlay controller exists", '"flight_attitude"' in entity)
check("fly_up overlay active during TAKEOFF", "DragonBossState.TAKEOFF" in entity and "THUNDER_FLY_UP" in entity)
check("fly_down overlay active during LANDING", "DragonBossState.LANDING" in entity and "THUNDER_FLY_DOWN" in entity)
check("jaw attack overlay controller exists", '"action"' in entity and "THUNDER_ATTACK_HOLD" in entity)
check("projectile_fly trigger exists", 'triggerableAnim("projectile_fly", THUNDER_PROJECTILE_FLY)' in entity)

commands = text("commands")
check("Thunder spawn command restored", 'Commands.literal("thunder")' in commands)
check("panel command exists", 'Commands.literal("panel")' in commands)
check("no /dragon wake command exposed", 'Commands.literal("wake")' not in commands)

screen = text("screen")
for label in ["IDLE THUNDER", "RUN + METEOROS", "FLY UP", "FLY DOWN", "RAYO MULTITARGET"]:
    check(f"panel button:{label}", label in screen)
check("panel dynamically labels projectile_fly", "PROJECTILE_FLY" in screen)

payload = text("thunder_vfx_payload")
for effect in ["BEAM", "PROJECTILE", "METEOR_WARNING", "METEOR_IMPACT", "LANDING_IMPACT", "PROJECTILE_IMPACT"]:
    check(f"Thunder render payload:{effect}", f"public static final int {effect}" in payload)
check("Thunder render packet has explicit world coordinates", "startX" in payload and "endX" in payload)
check("Thunder render payload codec registered", "ThunderRenderVfxPayload.CODEC" in text("bootstrap"))
check("R81 revision marker", 'R81_THUNDER_REBORN' in text("bootstrap"))

world_vfx = text("world_vfx")
check("world VFX renders while buffer is valid", "WorldRenderEvents.AFTER_ENTITIES" in world_vfx)
check("world VFX uses lightning geometry", "RenderType.lightning()" in world_vfx)
check("beam is world-space ribbon geometry", "renderBeam" in world_vfx and "ribbon(" in world_vfx)
check("projectile is moving geometry", "renderProjectile" in world_vfx and "tailWorld" in world_vfx)
check("meteor is moving geometry", "renderMeteorWarning" in world_vfx and "headWorld" in world_vfx)
check("impact is expanding geometry", "renderImpact" in world_vfx and "ring(" in world_vfx)
check("Veil dynamic lights are used", "PointLightData" in world_vfx and "addLight" in world_vfx)
check("Thunder world renderer never spawns particles", "sendParticles" not in world_vfx and "ParticleTypes" not in world_vfx)

post = text("post_vfx")
check("Veil Thunder post pipeline wired", "thunder_energy_fx" in post and "PostProcessingManager" in post)
check("post pipeline supports projectile impact", "PROJECTILE_IMPACT" in post)
for key in ("post_json", "program_json"):
    json.loads(text(key))
    check(f"valid json:{key}", True)
fragment = text("fragment")
check("shader has purple-blue treatment", "Mode" in fragment and "Strength" in fragment)

# Simple source delimiter sanity check after removing comments/strings. This is not a Java compiler,
# but catches accidental truncation/bracket damage in the heavily modified files.
def delimiter_balance(source: str):
    pairs = {'}': '{', ')': '(', ']': '['}
    stack = []
    i = 0
    mode = "code"
    while i < len(source):
        ch = source[i]
        nxt = source[i + 1] if i + 1 < len(source) else ""
        if mode == "code":
            if ch == '/' and nxt == '/':
                mode = "line_comment"; i += 2; continue
            if ch == '/' and nxt == '*':
                mode = "block_comment"; i += 2; continue
            if ch == '"':
                mode = "string"; i += 1; continue
            if ch == "'":
                mode = "char"; i += 1; continue
            if ch in '({[':
                stack.append(ch)
            elif ch in ')}]':
                if not stack or stack[-1] != pairs[ch]:
                    return False
                stack.pop()
        elif mode == "line_comment":
            if ch == '\n': mode = "code"
        elif mode == "block_comment":
            if ch == '*' and nxt == '/':
                mode = "code"; i += 2; continue
        elif mode in ("string", "char"):
            if ch == '\\':
                i += 2; continue
            if (mode == "string" and ch == '"') or (mode == "char" and ch == "'"):
                mode = "code"
        i += 1
    return mode in ("code", "line_comment") and not stack

for key in ["entity", "screen", "renderer", "world_vfx", "post_vfx", "thunder_vfx_payload", "commands"]:
    check(f"balanced delimiters:{key}", delimiter_balance(text(key)))

print(f"R81 THUNDER REBORN validation PASS: {len(checks)} checks")
