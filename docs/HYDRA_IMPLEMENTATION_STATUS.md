# LittleRoom Hydra → BossMystrix Fabric 1.21.1

## Stack

- Minecraft 1.21.1
- Java 21
- Fabric Loader / Fabric API
- Mojang mappings
- GeckoLib 4.8.3
- Sin MythicMobs
- Sin ModelEngine

## Implementado

### Assets/GeckoLib
- Conversión de los `.bbmodel` originales.
- Modelo principal, cabeza desprendida, ground break y parts.
- 23 animaciones del modelo principal importadas.
- Atlas de texturas para conservar las UV múltiples del source.
- Glowmask/emissive.
- 8 variantes geométricas para todas las combinaciones de cabeza 1/3/5 cortada.
- Sonidos originales.
- Flame font + 10 glyph textures.

### Boss/runtime
- Hydra entity nativa con 1000 HP.
- Bossbar.
- Persistencia/NBT de cabezas y estado relevante.
- Target/threat controller.
- State/timeline controller de combate server-authoritative.
- Bite 1–5.
- Stomp left/right.
- Tail swipe left/right.
- Leap-turn left/right.
- Flamethrower head 1/head 4.
- Head break 1/3/5.
- Severed head entity.
- Ground crack entity.
- Muerte custom.
- Camera recoil.
- Bleeding de muñones.

### Fidelidad de hitboxes/orígenes
- R13: `ob_torso` original (56x68x135 px) reconstruido con 3 hurtboxes animadas longitudinales; 29 proxies multipart totales a vida completa.
- R13: el AABB owner ya no es el cubo 5.3125; queda como footprint físico bajo de 3.5x2.0.
- Anchors generados desde los keyframes originales de Blockbench.
- Jaw por tick para mordidas.
- Foot anchors para stomp.
- 14 bones de cola sampleados para tail swipe.
- Jaw/target sampleados para flamethrower.
- Corrección del espacio local Blockbench/GeckoLib respecto al yaw de Minecraft.

### Diagnóstico
Ver `docs/HYDRA_DEBUG.md`.

## Pendiente de validación in-game

El código necesita pasar compilación real + pruebas dentro de Minecraft antes de marcarlo como release 1:1 final. En el entorno donde se generó este proyecto, el wrapper de Gradle no pudo descargar la distribución por fallo DNS hacia `services.gradle.org`; por eso no existe una afirmación falsa de “build verificado”.

Durante la primera ejecución real deben verificarse especialmente:

- imports/métodos exactos de Fabric/Mojmap/GeckoLib contra el classpath real;
- mixins de `Display`/`TextDisplay`;
- render scale/orientation;
- sincronización exacta de triggerable animations;
- volumen/pitch de sonidos;
- equivalencia visual y física de flame displays;
- conversión de `throw` MythicMobs a velocity vanilla;
- timings/alcances ataque por ataque;
- dedicated server sin clases client en common.

## Sources de referencia incluidas

`reference/hydra/` conserva los `.bbmodel` y YAML originales para comparar el port contra la implementación fuente. `tools/hydra/` contiene generadores para no mantener a mano geometrías/anchors derivados.

## R5 — corrección de animaciones/cabezas

Las capturas de R4 mostraron que los cuellos podían regresar al bind pose durante estados corporales
y quedar estirados después de cortar una cabeza. R5 corrige la arquitectura, no solo el síntoma:

- `idle_base` y `passive_p1` son controllers persistentes y concurrentes.
- Los estados p2..p10 son overlays independientes registrados por prioridad.
- Las 8 variantes de cabezas conservan exactamente los mismos 170 bones, parents y pivots.
- Al cortar una cabeza solo cambia la malla visible; no cambia el armature.
- Se detiene el timeline/controller de la cabeza cortada antes de cambiar el mask.
- `validate_animation_fidelity.py` compara 23/23 animaciones y 3963/3963 keyframes contra el `.bbmodel` original.
- `/bossmystrix debug anim` muestra las capas activas/último trigger.
- `/bossmystrix debug anim reset` limpia overlays de desarrollo sin apagar `idle_base + passive_p1`.

Ver `docs/HYDRA_ANIMATION_ARCHITECTURE.md` y `VALIDATION_REPORT_R5.txt`.
