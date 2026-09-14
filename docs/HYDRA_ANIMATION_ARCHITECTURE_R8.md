# Hydra animation architecture — R8

## The real low-head bug: legacy `.bbmodel` 4.10 directions

The LittleRoom source is not a Bedrock animation JSON. All four projects are generic/free-format
Blockbench `.bbmodel` files with `meta.format_version = 4.10`.

Blockbench changed its saved keyframe convention in file format 5.0. Before 5.0, serialized
keyframes store position X inverted and rotation X/Y inverted. R7 ignored that file-format rule and
then GeckoLib applied its own Bedrock rotation conversion while baking the generated JSON. This is
why the R7 Python pose check and the in-game screenshot disagreed.

R8 branches on the source file format instead of guessing:

- bbmodel `< 5`: animation rotation/position vectors are emitted in their legacy stored direction;
- bbmodel `>= 5`: editor-space values are converted to Bedrock/GeckoLib directions.

This applies to the Hydra, severed head, ground crack and parts animations.

## Passive rest pose

The 58 `passive` bones (5 head/neck chains + 8 tail bones) are still rebased at passive t=0 so a
GeckoLib controller reset has a safe elevated rest transform. The rebase is now mathematically
correct even for a passive bone with a non-zero static group rotation.

For legacy stored passive t=0 `p0` and static base rotation `b`, with `S(x,y,z)=(-x,-y,+z)`:

- geometry JSON rotation = `S(b) + p0`
- passive/attack rotation JSON on that bone = `storedKeyframe - p0`
- GeckoLib internal final rotation = `b + S(storedKeyframe)`

So the rebase changes the reset target but does not change any authored pose.

## Runtime controller layout

The controller architecture from R7 remains because it matches ModelEngine priority behavior well:

- `base`: permanent 83-bone merge of `idle` (25) + `passive` (58)
- `p2`: spot / H1 bite / H1 flamethrower
- `p3`: H2 bite
- `p4`: H3 bite
- `p5`: H4 bite / H4 flamethrower
- `p6`: H5 bite
- `p7`: turn / stomp / head_break
- `p8`: tail swipe
- `p9`: leap turn
- `p10`: death

Overlay transition ticks remain zero. The authored keyframes provide the attack motion; when an
overlay stops, the permanent base is exposed immediately rather than lerping toward a straight bind
chain.

## Runtime-equivalent pose validation

`tools/hydra/validate_base_pose_semantics.py` now implements GeckoLib 4.8.x semantics rather than
reading JSON vectors as if they were final bone values. At passive t=0 the generated R8 head pivots
are approximately:

- H1: y 8.613 blocks
- H2: y 11.033 blocks
- H3: y 7.930 blocks
- H4: y 13.875 blocks
- H5: y 7.361 blocks

This validator would fail on the R7 double-sign output that produced heads around/below the torso.

## Server hitboxes use the same math

`generate_combat_anchors.py` now consumes the generated GeckoLib geometry and animation resources,
not a separate interpretation of raw `.bbmodel` keyframes. It reproduces GeckoLib's pivot,
position, base rotation, animation rotation and transform order before writing Java Vec3 tables.
This keeps visible jaw/foot/tail/flamethrower motion and server-side combat anchors in one coordinate
system.

## Clean test procedure

Use a fresh test entity after changing the model/animation resources:

```mcfunction
/bossmystrix hydra clear
/bossmystrix hydra spawn
/bossmystrix debug status
/bossmystrix debug watch on
/bossmystrix debug anim
```

`debug status` must say `HydraPort=R8`. The expected idle/passive silhouette has five arced elevated
necks at different heights; an attack can lower its own head temporarily, then that head returns to
the elevated passive pose.
