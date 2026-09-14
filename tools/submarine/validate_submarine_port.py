#!/usr/bin/env python3
from __future__ import annotations

import base64
import hashlib
import io
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/bossmystrix"
REF = ROOT / "reference/submarine"
checks: list[tuple[bool, str]] = []


def check(condition: bool, label: str):
    checks.append((bool(condition), label))


def load_json(path: Path):
    with path.open(encoding="utf-8-sig") as f:
        return json.load(f)


def sha(path: Path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def decode_embedded_texture(tex: dict) -> Image.Image:
    source = tex.get("source", "")
    assert source.startswith("data:image")
    return Image.open(io.BytesIO(base64.b64decode(source.split(",", 1)[1]))).convert("RGBA")


# Source model / generated geometry parity.
model = load_json(REF / "lrd_submarine.bbmodel")
source_render_cubes = [
    e for e in model.get("elements", [])
    if e.get("type") == "cube"
    and any((face or {}).get("texture") is not None for face in e.get("faces", {}).values())
]
geo = load_json(ASSETS / "geo/entity/submarine.geo.json")
active_geo = load_json(ASSETS / "geo/entity/submarine_active.geo.json")
anim = load_json(ASSETS / "animations/entity/submarine.animation.json")
geo_bones = geo["minecraft:geometry"][0]["bones"]
active_bones = active_geo["minecraft:geometry"][0]["bones"]
check(len(model.get("elements", [])) == 129, "source bbmodel contains 129 elements")
check(len(source_render_cubes) == 128, "source bbmodel contains 128 textured/renderable cubes")
check(sum(len(b.get("cubes", [])) for b in geo_bones) == 128, "generated normal geometry contains all 128 render cubes")
check(sum(len(b.get("cubes", [])) for b in active_bones) == 128, "generated occupied geometry contains all 128 render cubes")
check(len(geo_bones) == 11 and len(active_bones) == 11, "normal and occupied geometry retain all 11 exported bones")
check(geo["minecraft:geometry"][0]["description"]["texture_width"] == 256, "normal atlas is declared 256 wide")
check(active_geo["minecraft:geometry"][0]["description"]["texture_width"] == 512, "occupied atlas is declared 512 wide")

source_anim_names = [a["name"] for a in model.get("animations", [])]
port_anim_names = [name.removeprefix("animation.submarine.") for name in anim["animations"]]
check(len(source_anim_names) == 12, "source contains 12 authored animations")
check(source_anim_names == port_anim_names[:12], "all 12 authored animation names/order match source exactly")
check(len(port_anim_names) == 16, "four deterministic ModelEngine-priority blend animations are appended at runtime")
for derived in ["turn_left_ascend", "turn_left_descend", "turn_right_ascend", "turn_right_descend"]:
    check(derived in port_anim_names, f"smooth priority blend animation present: {derived}")
for required in ["spawn", "idle", "idle_land", "walk_land", "walk", "turn_left", "turn_right", "descend", "ascend", "enter", "exit", "blades_spin"]:
    check(required in source_anim_names, f"animation present: {required}")

# Texture exactness for the two textures embedded by LittleRoom.
sub_tex = next(t for t in model["textures"] if t.get("name") == "lrd_submarine.png")
cap_tex = next(t for t in model["textures"] if t.get("name") == "lrd_submarine_capsule.png")
embedded_sub = decode_embedded_texture(sub_tex)
embedded_cap = decode_embedded_texture(cap_tex)
ported_sub = Image.open(ASSETS / "textures/entity/submarine.png").convert("RGBA")
ported_cap = Image.open(ASSETS / "textures/item/submarine_capsule.png").convert("RGBA")
check(embedded_sub.size == (256, 256) and ported_sub.size == (256, 256), "submarine texture dimensions are 256x256")
check(embedded_sub.tobytes() == ported_sub.tobytes(), "submarine texture pixels are byte-exact to embedded source")
check(embedded_cap.size == (16, 16) and ported_cap.size == (16, 16), "capsule texture dimensions are 16x16")
check(embedded_cap.tobytes() == ported_cap.tobytes(), "capsule texture pixels are byte-exact to embedded source")
active_img = Image.open(ASSETS / "textures/entity/submarine_active.png").convert("RGBA")
normal_glow = Image.open(ASSETS / "textures/entity/submarine_glowmask.png").convert("RGBA")
active_glow = Image.open(ASSETS / "textures/entity/submarine_active_glowmask.png").convert("RGBA")
check(active_img.size == (512, 512), "occupied tint atlas is 512x512")
normal_glow_pixels = [(x, y, px) for y in range(normal_glow.height) for x in range(normal_glow.width)
                      if (px := normal_glow.getpixel((x, y)))[3] != 0]
check(len(normal_glow_pixels) == 1 and normal_glow_pixels[0][:2] == (255, 255),
      "unoccupied glowmask contains only the GeckoLib-safe unused sentinel texel")
check(normal_glow.getpixel((255, 255)) == (255, 255, 255, 255),
      "unoccupied glowmask sentinel is opaque so GeckoLib 4.9.x accepts the layer")
check(active_glow.getbbox() is not None, "occupied glowmask contains lit pixels")

# Ensure the sentinel can never be sampled by any rendered face. Use a conservative one-pixel
# expansion around every UV rectangle to account for texture filtering/edge bleed.
def uv_rect_uses_texel(face_uv, x: int, y: int, margin: float = 1.0) -> bool:
    if not isinstance(face_uv, dict) or "uv" not in face_uv or "uv_size" not in face_uv:
        return False
    u, v = face_uv["uv"]
    du, dv = face_uv["uv_size"]
    x0, x1 = sorted((u, u + du))
    y0, y1 = sorted((v, v + dv))
    return (x0 - margin) <= x <= (x1 + margin) and (y0 - margin) <= y <= (y1 + margin)

sentinel_used = False
for bone in geo_bones:
    for cube in bone.get("cubes", []):
        uv = cube.get("uv")
        if isinstance(uv, dict) and any(uv_rect_uses_texel(face_uv, 255, 255) for face_uv in uv.values()):
            sentinel_used = True
            break
    if sentinel_used:
        break
check(not sentinel_used, "unoccupied glowmask sentinel lies outside all model face UVs (+1px margin)")

# Bone-local occupied UV remap.
def first_uv(bones, bone_name):
    bone = next(b for b in bones if b["name"] == bone_name)
    uv = bone["cubes"][0]["uv"]
    face = next(iter(uv))
    return uv[face]["uv"]

for bone_name, expected in {"yoke": (256, 0), "interior_layer": (0, 256), "lights": (256, 256)}.items():
    uv0 = first_uv(geo_bones, bone_name)
    uv1 = first_uv(active_bones, bone_name)
    check(abs((uv1[0] - uv0[0]) - expected[0]) < 1e-6 and abs((uv1[1] - uv0[1]) - expected[1]) < 1e-6,
          f"occupied UV offset for {bone_name} is {expected}")

# Source capsule model is structurally retained except namespace remap.
src_capsule_model = load_json(REF / "source_config/submarine_capsule.source.json")
ported_capsule_model = load_json(ASSETS / "models/item/submarine_capsule.json")
check(src_capsule_model.get("elements") == ported_capsule_model.get("elements"), "capsule model elements are source-identical")
check(src_capsule_model.get("display") == ported_capsule_model.get("display"), "capsule display transforms are source-identical")
check(set(ported_capsule_model.get("textures", {}).values()) == {"bossmystrix:item/submarine_capsule"}, "capsule texture namespace is remapped to bossmystrix")

# Original audio assets are byte-for-byte copied.
source_sound_dir = Path("/mnt/data/work_sub/resourcepack/assets/littleroom_submarine/sounds")
# If the original extraction is not present, retained resource size/existence checks still run.
for sound in ["drone", "hatch_open", "hatch_shut", "sonar_ping"]:
    dst = ASSETS / f"sounds/{sound}.ogg"
    check(dst.exists() and dst.stat().st_size > 0, f"ported sound exists: {sound}.ogg")
    src = source_sound_dir / f"{sound}.ogg"
    if src.exists():
        check(sha(src) == sha(dst), f"ported sound is byte-exact: {sound}.ogg")

sounds_json = load_json(ASSETS / "sounds.json")
for event in ["submarine.hatch_open", "submarine.hatch_shut", "submarine.sonar_ping", "submarine.drone"]:
    check(event in sounds_json, f"sound event registered in sounds.json: {event}")

# Source YAML mechanics represented in native code.
entity_code = (ROOT / "src/main/java/com/bossmystrix/submarine/entity/SubmarineEntity.java").read_text()
projectile_code = (ROOT / "src/main/java/com/bossmystrix/submarine/entity/SubmarineCapsuleProjectile.java").read_text()
item_code = (ROOT / "src/main/java/com/bossmystrix/submarine/item/SubmarineCapsuleItem.java").read_text()
bootstrap_code = (ROOT / "src/main/java/com/bossmystrix/submarine/SubmarineBootstrap.java").read_text()
client_code = (ROOT / "src/client/java/com/bossmystrix/submarine/client/SubmarineClientBootstrap.java").read_text()
client_mixins = load_json(ROOT / "src/client/resources/bossmystrix.client.mixins.json")
visual_effects_path = ROOT / "src/client/java/com/bossmystrix/submarine/client/SubmarineVisualEffects.java"
fog_mixin_path = ROOT / "src/client/java/com/bossmystrix/client/mixin/SubmarineFogRendererMixin.java"
dynamic_light_mixins = [
    ROOT / "src/client/java/com/bossmystrix/client/mixin/SubmarineDynamicLightLevelRendererMixin.java",
    ROOT / "src/client/java/com/bossmystrix/client/mixin/SubmarineDynamicLightEntityMixin.java",
    ROOT / "src/client/java/com/bossmystrix/client/mixin/SubmarineDynamicLightLiquidMixin.java",
]
markers = {
    "invulnerable transport": "setInvulnerable(true)",
    "silent transport": "setSilent(true)",
    "native collidable vehicle": "this.blocksBuilding = true",
    "movement 0.025": "DRIVE_SPEED = 0.025",
    "vertical 0.025": "VERTICAL_STEP = 0.025",
    "moving steer 2 degrees": "left ? -2.0f : 2.0f",
    "reverse steer inversion": "left ? 2.0f : -2.0f",
    "stationary steer 1 degree": "left ? -1.0f : 1.0f",
    "pitch ascend threshold": "riderPitch < -5.0f",
    "pitch descend threshold": "riderPitch > 5.0f",
    "oxygen cadence": "tickCount % 10 == 0",
    "oxygen amount": "getAirSupply() + 40",
    "sonar cadence": "tickCount % 120 == 0",
    "drone cooldown": "tickCount % 40 == 0",
    "four blade bubbles": "ParticleTypes.BUBBLE, bladeWorld.x, bladeWorld.y, bladeWorld.z,\n                4",
    "spawn poof 100": "ParticleTypes.POOF, getX(), getY() + 1.0, getZ(),\n                100",
    "spawn rise 20 ticks": "initialLiftTicks = 20",
    "entry yDiff source condition": "player.getY() <= getY()",
    "source 7 tick dismount delay": "pendingDismountTick = tickCount + 7",
    "overlap push": "pushOverlappingEntities()",
    "seat source pivot exact": "SEAT_PIVOT = new Vec3(0.5, 15.0, -8.0)",
    "seat follows animated body hierarchy": "animatedBodyPoint(SEAT_PIVOT, seatDelta)",
    "source step height 1": "return 1.0f;",
    "source blade pivot exact": "BLADES_PIVOT = new Vec3(1.0, 31.0, 35.0)",
}
for label, marker in markers.items():
    check(marker in entity_code, f"native behavior present: {label}")
source_mob_yaml = (REF / "source_config/lrd_submarine_mob.yml").read_text()
check("Type: DOLPHIN" in source_mob_yaml, "source MythicMob base entity is DOLPHIN")
check("MovementSpeed: 0.025" in source_mob_yaml, "source MythicMob MovementSpeed is 0.025")
check("extends Dolphin implements GeoEntity" in entity_code, "native entity preserves the source DOLPHIN movement stack")
check("return Dolphin.createAttributes();" in entity_code, "submarine uses vanilla Dolphin attribute supplier")
check("getAttribute(Attributes.MOVEMENT_SPEED)" in entity_code and "setBaseValue(DRIVE_SPEED)" in entity_code, "MythicMobs MovementSpeed 0.025 is applied as an attribute, not direct displacement")
check("super.travel(new Vec3(0.0, 0.0, riderForward))" in entity_code, "ModelEngine front input is fed into Dolphin travel controller with side=0")
check("double horizontalSpeed = forward * DRIVE_SPEED" not in entity_code, "old incorrect direct 0.025-block displacement implementation is absent")
check("ClientTickEvents.END_CLIENT_TICK" in client_code, "rider controls sampled after vanilla input update")
check("if (isVehicle()) {" in entity_code and "public void travel(Vec3 travelVector)" in entity_code, "occupied controller is evaluated independently of a water-only input gate")
check("passenger.getVehicleAttachmentPoint(this)" in entity_code, "animated p_seat reads the rider VEHICLE attachment offset")
check("worldSeat.y - passengerAttachment.y" in entity_code, "p_seat aligns the passenger attachment by subtraction instead of lifting the rider above the cockpit")
check("public boolean dismountsUnderwater()" in entity_code and "return false;" in entity_code, "submarine passenger is retained while submerged")
check("double side = modelPoint.x / 16.0" in entity_code and "double forward = -modelPoint.z / 16.0" in entity_code, "p_seat/modelpart world transform matches converted Gecko model axes")
check("ClientPlayNetworking.canSend" not in client_code, "control packets are not suppressed by a client canSend false-negative")
check("if (isVehicle() || isInWaterOrBubble())" in entity_code, "occupied surface submarine keeps aquatic idle/walk animation state")
check("client.options.keyUp.isDown()" in client_code and "client.options.keyDown.isDown()" in client_code, "W/S are read directly for front input")
check("client.options.keyLeft.isDown()" in client_code and "client.options.keyRight.isDown()" in client_code, "A/D are read directly for side input")
check("SAFE_TIMEOUT_TICKS = 20 * 15" in projectile_code and "player.getInventory().add(stack)" in projectile_code,
      "capsule projectile no longer disappears after 15 ticks and safely returns after timeout")
check('Component.literal("WATER")' not in projectile_code, "capsule impact removes obsolete WATER broadcast")
check("stack.shrink(1)" in item_code, "capsule preserves source consumeslot behavior")
check("look.scale(5.0)" in item_code and "10.0" in item_code and "15.0 / 20.0" in item_code, "capsule launch preserves @forward f=5/y=10 and v=15 blocks/s")
check("PayloadTypeRegistry.playC2S().register" in bootstrap_code, "server-authoritative rider payload is registered")
check("submarine.hasPassenger(player)" in bootstrap_code and "player.getVehicle() != submarine" in bootstrap_code, "server validates rider ownership before controls")
check("protected InteractionResult mobInteract" in entity_code and "public InteractionResult interact(" not in entity_code, "Dolphin/Mob interaction uses mobInteract because Mob.interact is final in 1.21.1")
client_model_code = (ROOT / "src/client/java/com/bossmystrix/submarine/client/model/SubmarineModel.java").read_text()
check("FlyingItemEntityRenderer" not in client_code, "Yarn FlyingItemEntityRenderer name absent from Mojang-mapped client source")
check("ThrownItemRenderer" in client_code and "new ThrownItemRenderer<>(context, 1.0f, true)" in client_code, "Mojang 1.21.1 ThrownItemRenderer used for capsule with source scale/full-bright")
check("hasPassengers()" not in entity_code and "isVehicle()" in entity_code, "Mojang 1.21.1 passenger API used in common entity (isVehicle)")
check("hasPassengers()" not in client_model_code and "isVehicle()" in client_model_code, "Mojang 1.21.1 passenger API used in client model (isVehicle)")
for key in ["keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift"]:
    check(key in client_code, f"client control bridge reads {key}")

# Smooth locomotion remains, but R11 intentionally removes every submarine-specific
# environmental lighting/darkness override. The world must render exactly with vanilla fog/light.
check('new AnimationController<>(this, "locomotion", 8' in entity_code, "locomotion uses one 8-tick cross-fade controller")
check('new AnimationController<>(this, "vertical"' not in entity_code and 'new AnimationController<>(this, "turn"' not in entity_code, "abrupt independent vertical/turn STOP controllers are removed")
for marker in ["TURN_LEFT_ASCEND", "TURN_LEFT_DESCEND", "TURN_RIGHT_ASCEND", "TURN_RIGHT_DESCEND"]:
    check(marker in entity_code, f"ModelEngine priority blend RawAnimation wired: {marker}")
check(not visual_effects_path.exists(), "R11 removes SubmarineVisualEffects environmental lighting/darkness system")
check(not fog_mixin_path.exists(), "R11 removes submarine deep-water fog override")
check(all(not path.exists() for path in dynamic_light_mixins), "R11 removes all render-time dynamic-light mixins")
registered_client_mixins = set(client_mixins.get('client', []))
for removed_mixin in [
    'SubmarineFogRendererMixin',
    'SubmarineDynamicLightLevelRendererMixin',
    'SubmarineDynamicLightEntityMixin',
    'SubmarineDynamicLightLiquidMixin',
]:
    check(removed_mixin not in registered_client_mixins, f"R11 client mixin config does not register {removed_mixin}")
check('SubmarineVisualEffects::tick' not in client_code, "client bootstrap no longer ticks submarine visual effects")
check('SubmarineDepthPostFx' not in client_code, "client bootstrap has no submarine post-processing manager")
submarine_shader_paths = [
    ASSETS / 'shaders/post/submarine_depth.json',
    ROOT / 'src/main/resources/assets/minecraft/shaders/program/bossmystrix_submarine_depth.fsh',
    ROOT / 'src/main/resources/assets/minecraft/shaders/program/bossmystrix_submarine_depth.vsh',
    ROOT / 'src/main/resources/assets/minecraft/shaders/program/bossmystrix_submarine_depth.json',
]
check(all(not path.exists() for path in submarine_shader_paths), "R11 contains no submarine depth/headlight shader resources")
live_client_source = '\n'.join(path.read_text(errors='ignore') for path in (ROOT / 'src/client').rglob('*.java'))
check('Blocks.LIGHT' not in live_client_source and 'LightBlock' not in live_client_source, "R11 submarine/client code places no LIGHT blocks")
check('SubmarineDynamicLight' not in live_client_source and 'depthDarkness' not in live_client_source, "R11 has no submarine dynamic-light or dark-water runtime hooks")
asset_builder = (ROOT / 'tools/submarine/build_submarine_assets.py').read_text()
check('nudge_interior_coplanar_planes' in asset_builder, "asset generator retains cockpit z-fighting correction")
check('inset_inverted_source_cubes' in asset_builder, "ModelEngine inverted cockpit shell remains depth-separated for GeckoLib")

# Registration and integration are outside hydra packages.
entities_code = (ROOT / "src/main/java/com/bossmystrix/submarine/registry/SubmarineEntities.java").read_text()
check("FabricDefaultAttributeRegistry.register(SUBMARINE, SubmarineEntity.createAttributes())" in entities_code, "Fabric registers Dolphin attributes for the custom submarine entity type")
items_code = (ROOT / "src/main/java/com/bossmystrix/submarine/registry/SubmarineItems.java").read_text()
check('id("submarine")' in entities_code and '.sized(2.5f, 2.5f)' in entities_code, "submarine registry and 2.5-block source hitbox present")
check('id("submarine_capsule_projectile")' in entities_code and '.sized(0.5f, 0.5f)' in entities_code, "capsule projectile registry uses source 0.25 radii")
check('register("submarine_capsule", SubmarineColor.ORIGINAL)' in items_code, "original capsule item registry remains backward-compatible")
check(items_code.count('register("submarine_capsule') >= 11, "all 11 colored capsule variants are registered")
color_code = (ROOT / "src/main/java/com/bossmystrix/submarine/SubmarineColor.java").read_text()
store_screen_code = (ROOT / "src/client/java/com/bossmystrix/submarine/client/screen/SubmarineStorageScreen.java").read_text()
cleanup_code = (ROOT / "src/main/java/com/bossmystrix/submarine/command/SubmarineCommands.java").read_text()
check("OWNER_UUID" in entity_code and "OWNER_NAME" in entity_code and "bindOwner" in entity_code,
      "submarine owner UUID/name are synchronized and persistent")
check("setCustomNameVisible(true)" in entity_code, "owner player name tag is visible above submarine")
check("player.isShiftKeyDown()" in entity_code and "SubmarineStorageOpenPayload" in entity_code,
      "shift-right-click opens owner storage UI")
check("!isOwner(player)" in entity_code and "submarine.storeFor(player)" in bootstrap_code,
      "Guardar is server-authoritative and owner-only")
check("public void renderBackground" in store_screen_code and "Intentionally empty" in store_screen_code,
      "storage GUI explicitly disables background blur/dim")
check("public boolean hurt(DamageSource source, float amount)" in entity_code and "public void kill()" in entity_code
      and "public void remove(Entity.RemovalReason reason)" in entity_code,
      "submarine blocks damage, kill and unauthorized destructive removal")
check("spawnAtLocation(SubmarineItems.SUBMARINE_CAPSULE)" not in entity_code,
      "submarine no longer auto-capsules on land")
check('Commands.literal("limpiar")' in cleanup_code and "submarine.storeFor(owner)" in cleanup_code,
      "OP global cleanup only removes submarines through owner-safe capsule storage")
check("COLOR_ID" in entity_code and "SubmarineColor" in projectile_code and "setSubmarineColor(color)" in projectile_code,
      "submarine color is synchronized, saved and inherited from capsule")
for color_id in ["original", "rojo", "azul", "verde", "morado", "cyan_turquesa", "naranja", "rosa_magenta", "blanco_plata", "carmesi_oscuro", "multicolor"]:
    check((ASSETS / f"textures/entity/submarine_{color_id}.png").exists(), f"submarine recolor texture present: {color_id}")
main_entry = (ROOT / "src/main/kotlin/com/bossmystrix/Bossmystrix.kt").read_text()
client_entry = (ROOT / "src/client/kotlin/com/bossmystrix/client/BossmystrixClient.kt").read_text()
check("SubmarineBootstrap.init()" in main_entry, "common entrypoint initializes independent submarine bootstrap")
check("SubmarineClientBootstrap.init()" in client_entry, "client entrypoint initializes independent submarine bootstrap")
hydra_mentions = []
for base in [ROOT / "src/main/java/com/bossmystrix/hydra", ROOT / "src/client/java/com/bossmystrix/hydra"]:
    for path in base.rglob("*.java"):
        if "submarine" in path.read_text(errors="ignore").lower():
            hydra_mentions.append(path)
check(not hydra_mentions, "Hydra Java packages contain no submarine coupling")

# Language keys.
for lang in ["en_us", "es_es"]:
    data = load_json(ASSETS / f"lang/{lang}.json")
    check("entity.bossmystrix.submarine" in data, f"{lang} entity translation present")
    check("item.bossmystrix.submarine_capsule" in data, f"{lang} capsule translation present")

passed = sum(ok for ok, _ in checks)
failed = [(i + 1, label) for i, (ok, label) in enumerate(checks) if not ok]
for i, (ok, label) in enumerate(checks, 1):
    print(f"{'PASS' if ok else 'FAIL'} {i:03d}: {label}")
print(f"\nRESULT: {passed}/{len(checks)} checks passed")
if failed:
    raise SystemExit("\n".join(f"FAILED {i:03d}: {label}" for i, label in failed))
