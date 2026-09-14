# Thunder Dragon R101 — raid de 150 participantes

R101 amplía el proyecto R100 para Minecraft 1.21.1 / Fabric. El modelo principal, su rig y sus animaciones originales se mantienen. Los 12 nuevos modelos son armas y construcciones de energía que el dragón invoca durante los ataques; no son 12 dragones adicionales.

## Qué cambia

- 12 geometrías `.geo.json` distintas, editables en Blockbench, cargadas realmente por el render: lanza, chakram, prisma, hoja, martillo, corona, tridente, guadaña, tótem, jaula, shuriken y taladro.
- Cuatro familias de daño con su silueta señalizada: disco, anillo con centro seguro, cruz con cuadrantes seguros y franja. Las 12 variantes visuales comparten estas cuatro familias; no se presentan como 12 mecánicas distintas.
- Avisos de al menos 32 ticks por defecto (1,6 segundos a 20 TPS). El área queda fijada cuando se anuncia. El modelo flota y baja en los últimos 10 ticks; el cliente reproduce el impacto a partir de la marca temporal recibida.
- Rayos multiblanco, barrido de boca y cadenas dañinas: posición fijada, 22 ticks de aviso y comprobación geométrica/obstáculos antes del daño. Se sustituyen los golpes instantáneos dirigidos al jugador aunque ya se hubiera apartado.
- Lanzas, minas, meteoros, multishot, fragmentos y rayos reparten objetivos sin sesgo permanente hacia los primeros de la lista. Los proyectiles seleccionados ya no repiten al mismo jugador dentro de una oleada.
- Centro de las técnicas terrestres/aéreas fijado al inicio: las áreas de las técnicas ya anunciadas no se desplazan con la media de los jugadores durante el lanzamiento.
- Meteoros de carrera y lluvia usan la superficie local, conservando el soporte de plataformas altas de R100.
- Luz violeta/azul con oclusión, límites compartidos entre los efectos de Thunder y luz ambiental del boss, menos saturación a blanco y desvanecimiento suave. Bloom selectivo de nueve muestras; se elimina la segunda ruta de postprocesado Thunder por evento.
- La calidad reduce modelos decorativos, subdivisiones y luces. Los contornos de peligro nuevos tienen un presupuesto separado que prioriza los más cercanos.
- Los VFX antiguos se agrupan en paquetes de hasta 64 efectos al finalizar el tick del mundo. Los nuevos ataques usan un paquete de hasta 12 avisos por oleada y un mensaje de cancelación al detenerse.

## Qué significa «150 simultáneos»

El director mantiene hasta 150 jugadores elegibles dentro del `targetRange` del boss (160 bloques en la configuración incluida), en la misma dimensión, vivos y en supervivencia/aventura. Creativos y espectadores quedan excluidos.

Todos participan en la misma pelea. Las advertencias y ataques se distribuyen por oleadas: con 150 participantes estables, se seleccionan 12 objetivos nuevos cada 10 ticks; todos entran en la rotación en 13 oleadas. El director tiene un cursor independiente del de las técnicas antiguas, para que estas no impidan completar la rotación. Esto no genera 150 entidades proyectil ni 150 tareas por tick.

El primer aviso llega después de 20 ticks de activación. La primera rotación completa anuncia a los 150 en aproximadamente 7 segundos a 20 TPS; el tiempo real aumenta si baja el TPS o el ataque de furia pausa nuevas oleadas. Los impactos siguen al aviso, no ocurren todos a la vez. Un área puede alcanzar a varios jugadores que permanezcan dentro de ella.

No se ha realizado una prueba con 150 clientes de Minecraft conectados. Las pruebas de selección no son una medición de TPS/FPS; se requiere una prueba real con el modpack, mapa, servidor y clientes del evento.

## Configuración y uso

`config/bossmystrix/thunder-raid.json`:

| Opción | Valor incluido | Efecto |
|---|---:|---|
| `enabled` | `true` | Activa la capa adicional de raid. |
| `maxParticipants` | `150` | Máximo de participantes; límite admitido 150. |
| `rosterRefreshTicks` | `10` | Actualización espacial como máximo cada 0,5 s a 20 TPS. |
| `targetsPerWave` | `12` | Máximo de nuevos objetivos; grupos pequeños reciben menos. |
| `waveIntervalTicks` | `10` | Separación entre oleadas. |
| `warningTicks` | `32` | Anticipación del aviso; mínimo permitido 24. |
| `maxPendingStrikes` | `96` | Máximo de impactos nuevos pendientes. |
| `damageMultiplier` | `0.45` | Factor sobre el daño del Thunder configurable en su panel. |

Se conserva la vida base de 200.000 de la configuración R100. El daño pasa por `hurt` de Minecraft, con armadura, invulnerabilidad y reglas existentes; no es daño verdadero. El director limita a un impacto suyo por jugador y tick. Esto no limita los otros ataques del boss ni los de otras entidades.

1. Instala la misma revisión R101 en servidor y clientes; los nuevos paquetes requieren ambos lados actualizados.
2. Genera el boss con `/bossmystrix dragon spawn thunder` y abre `/bossmystrix dragon panel` como OP nivel 2.
3. Despiértalo y habilita AUTO IA y MULTITARGET. La capa de raid requiere además `maxConcurrentAttacks > 0` en su configuración base. La furia de cinco segundos deja terminar avisos previos y pausa nuevas oleadas.
4. `/bossmystrix dragon status` muestra participantes, impactos pendientes, máximo observado, resueltos y avisos omitidos por límites/celdas no cargadas.
5. `/bossmystrix dragon raidreload` relee el JSON para los bosses que se generen después; no modifica a mitad de pelea el snapshot de un boss existente.
6. `/bossmystrix dragon sleep` cancela los avisos de raid y sus impactos pendientes. Muerte, eliminación y desconexión/cambio de mundo limpian el estado correspondiente.

No se cargan chunks para crear los ataques nuevos. La cola de ataques antiguos admite como máximo 256 entradas combinadas en los puntos de admisión protegidos; el máximo de rayos retrasados es 48 y el de plataformas de terreno levantadas es 6. Las plataformas antiguas siguen siendo bloques reales; la capa nueva no cambia bloques del mundo.

## Calidad del cliente

Opciones de JVM, sin cambiar daño ni selección del servidor:

- `-Dbossmystrix.visuals=medium`: menos luces y geometría. También admite `low`, `high` (predeterminado) y `ultra`.
- `-Dbossmystrix.thunder.distortion=0`: elimina la distorsión del nuevo postprocesado, útil para VR. Predeterminado: `0.25`.
- `-Dbossmystrix.thunder.disablePost=true`: desactiva este postprocesado y conserva geometrías/avisos/luces. No desactiva el temblor de cámara configurado en otros sistemas.

Los modelos se cargan desde `assets/bossmystrix/geo/thunder_fx/`. La recarga de recursos reconstruye la geometría una sola vez. El lector admite los cubos y sus pivotes/rotaciones de los archivos entregados; mantiene identidad en las transformaciones de hueso, no es un reproductor completo de rigs externos. Los colores se asignan por hueso `shell`, `accent` y `core` desde el render, sin una textura raster nueva.

`THUNDER_R101_MODELS.png` es una vista de las geometrías exportadas, no una captura dentro del juego.

## Compilación y validación

Java 21. En Windows: `.\gradlew.bat clean build --no-daemon`. El wrapper faltaba en el ZIP R100 y ahora se incluye completo, con SHA-256 fijado para Gradle 9.5.1. El build validado resolvió el marcador original `1.17-SNAPSHOT` a Fabric Loom 1.17.20.

Se conserva Fabric Loader 0.19.3, Fabric API 0.116.15+1.21.1, GeckoLib 4.8.3, Veil 4.1.4 y Fabric Language Kotlin 1.13.13+kotlin.2.4.10. No se incrustan copias nuevas de Veil. Usa la combinación de Veil/VLU/ImGuiMC compatible que ya utilizabas con R100.

`tools/dragon/run_r101_checks.py` ejecuta las clases de producción de selección y colisión con Java, y valida los archivos de geometría. `tools/dragon/generate_thunder_raid_models.py` reproduce los modelos. Consulta `VALIDATION_R101.md` para el resultado real de la compilación y sus límites.

Referencias técnicas consultadas: [red de Fabric](https://wiki.fabricmc.net/tutorial:networking) y [recursos y render de Veil](https://github.com/FoundryMC/Veil/wiki). Se conservan las llamadas de la API 4.1.4 de R100; la documentación general de Veil puede describir versiones posteriores.
