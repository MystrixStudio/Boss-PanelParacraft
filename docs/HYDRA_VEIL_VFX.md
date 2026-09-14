BossMystrix Hydra - Veil VFX / Entity Lights
Minecraft: 1.21.1 | Java: 21 | Fabric
Runtime renderer: Veil 4.1.4
Veil Light Utility: optional design tool only (not a runtime dependency of Hydra logic)

CURRENT LIGHTING ARCHITECTURE
=============================
HYDRA PRESENCE
- Every client that is tracking a Hydra builds the same local Veil aura rig from entity state.
- <=48 blocks: 6 persistent lights (body core + five head lights).
- <=80 blocks: 3 persistent lights.
- <=120 blocks: 1 body/core light.
- Global persistent Hydra cap: 12 lights per client.
- Presence updates run at 10 Hz; handles are reused, not recreated every tick/frame.
- No world entity scan, no per-tick VFX packets and no VFX log spam.
- Raymarched in-scattering is disabled for the persistent aura.

HYDRA ATTACK LIGHTS
- BITE: primary jaw cue + close secondary light.
- STOMP: ground impact light + local secondary impact nodes.
- TAIL: multiple authored points along the active tail.
- LEAP: body core + lateral air/aura nodes.
- FLAMETHROWER: up to 5 points distributed along the authored flame path.
- FIREBALL CHARGE: up to 4 charge/path lights in front of the active jaw.
- ROAR: body core + all five head positions (up to 6).
- SUMMON: center + ritual ring nodes (up to 5).
- LANDING: center impact + expanding ring nodes (up to 5).
- HEAD BREAK: exact cut anchor + local burst nodes.
- DEATH: body + all five heads (up to 6).

Hydra transient hard budget:
- Maximum 12 attack lights per client across all Hydras.
- Full authored count <=44 blocks.
- Max 4 nodes <=68 blocks.
- Max 2 nodes <=92 blocks.
- Primary node only <=120 blocks.
- Primary attack node follows motion at 20 Hz.
- Secondary/decorative nodes update at 10 Hz.
- In-scattering is disabled.
- DDA occlusion is reserved for primary lights that actually touch world geometry.

MULTIPLAYER VISIBILITY
======================
- Hydra attack-light events are sent with Fabric PlayerLookup.tracking(hydra).
- That means every client actually tracking/rendering the boss receives the same attack-light event.
- Persistent Hydra aura needs no custom per-tick network traffic; it is created from normal entity tracking.

VEIL SCREEN POST-PROCESSING
===========================
One bossmystrix:hydra_screen_fx Veil pipeline contains five lightweight modes:
- ROAR: radial pressure distortion + restrained chromatic split.
- IMPACT/LANDING: expanding shock ring.
- CORRUPTION: edge-biased infected distortion with readable center/crosshair.
- STUN/QTE: purple double-vision/chromatic distortion.
- FLAMETHROWER HEAT: lightweight heat refraction + cyan/magenta tint.

F5 / PERSPECTIVE GUARANTEE
==========================
- VFX lifetime belongs to gameplay state/entity state, never to first/third person.
- No getCameraType(), getPerspective(), isFirstPerson or CameraType branch exists in the managers.
- F5 therefore cannot STOP or clear an active Hydra light/post-FX state.
- The Veil post pipeline is health-checked at low frequency and restored only when necessary.

SUBMARINE AREA LIGHTING
=======================
- Every tracked submarine is eligible for a color-aware Veil AreaLight attached to its hull.
- The same light is created independently on every client tracking that submarine, so it is not owner-only.
- AreaLight uses the submarine paint color; MULTICOLOR animates locally.
- Two close-range PointLights accent bow and stern.
- Area range: 112 blocks. Accent range: 52 blocks. Updates: 10 Hz.
- Global submarine hard cap per client: 12 AreaLights, 6 accent rigs (12 point lights), and max 2 occluded AreaLights.
- If more submarines are loaded, the nearest ones are prioritized instead of allowing unbounded GPU light growth.
- No custom lighting packet, no minecraft:light blocks, no chunk mutation, no camera checks and no per-tick logging.
- Raymarched in-scattering is disabled; DDA occlusion is limited to the two nearest close AreaLights.

DEPENDENCIES
============
- foundry.veil:veil-fabric-1.21.1:4.1.4
- fabric.mod.json requires veil 4.1.4.
- veil-light-utility remains optional/suggested only.

VALIDATION
==========
Run:
  python tools/validate_veil_vfx.py
  python tools/validate_submarine_veil_lights.py

The validators parse all JSON, verify Veil wiring, multiplayer tracking, F5 independence, hard
light budgets, absence of world scans/log spam, and run a Java syntax-diagnostic smoke test.

BUILD NOTE
==========
The supplied project still lacks gradle/wrapper/gradle-wrapper.jar and
gradle/wrapper/gradle-wrapper.properties, so a dependency-aware ./gradlew build cannot be run
from this checkout until those wrapper files are restored. The validators are not a replacement
for a real Gradle compile.
