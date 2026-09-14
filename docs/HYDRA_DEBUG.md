# BossMystrix Hydra — Debug y diagnóstico

El port incluye un subsistema de diagnóstico propio. Está pensado para que los errores de la Hydra sean visibles tanto en **archivos** como en **chat**, sin depender únicamente de `latest.log` de Minecraft.

## Carpeta de runtime

Al iniciar Minecraft o el servidor se crea automáticamente:

```text
.minecraft/bossmystrix-debug/        # cliente/singleplayer
bossmystrix-debug/                   # raíz del servidor dedicado
├── README.txt
├── settings.properties
├── latest.log
├── sessions/
│   └── hydra-YYYY-MM-DD_HH-mm-ss.log
├── errors/
│   └── HYDRA-YYYY-MM-DD_HH-mm-ss-NNN.txt
├── reports/
│   └── health-YYYY-MM-DD_HH-mm-ss.txt
└── snapshots/
    └── hydra-<entityId>-<reason>-YYYY-MM-DD_HH-mm-ss.txt
```

### `latest.log`
Stream de diagnóstico de la sesión actual. Incluye startup, target changes, ataques, hits, cabezas, proyectiles de fuego, snapshots, warnings, rendimiento y errores.

### `sessions/`
Histórico completo por arranque. Sirve para comparar un problema entre sesiones sin sobrescribir el log anterior.

### `errors/`
Un archivo por excepción. Cada error recibe un ID único, por ejemplo:

```text
HYDRA-2026-08-21_14-55-03-001
```

Ese mismo ID aparece en chat. El reporte contiene entorno Java/OS, versiones de mods, estado de la Hydra, estado del controlador de combate y stack trace.

### `reports/`
Health checks automáticos/manuales. Comprueban assets críticos, geometrías de las ocho combinaciones de cabezas, animaciones, bones, texturas, sonidos, flame glyphs y estado runtime de las Hydras cargadas.

### `snapshots/`
Dumps manuales de una Hydra cercana. Incluyen posición, yaw, vida, target, máscaras de cabezas, cooldowns, locks, timelines de ataques, threat entries y fault state.

## Chat y comandos

Requieren permission level 2:

```text
/bossmystrix hydra spawn
/bossmystrix debug help
/bossmystrix debug folder
/bossmystrix debug status
/bossmystrix debug report
/bossmystrix debug dump
/bossmystrix debug errors
/bossmystrix debug recover
/bossmystrix debug watch on
/bossmystrix debug watch off
/bossmystrix debug verbose on
/bossmystrix debug verbose off
```

También existe el alias `/hydra spawn`.

### Flujo recomendado cuando algo falla

1. Mira el ID rojo mostrado en chat.
2. Ejecuta `/bossmystrix debug errors`.
3. Abre `bossmystrix-debug/errors/<ID>.txt`.
4. Ejecuta `/bossmystrix debug dump` cerca de la Hydra para guardar el estado actual.
5. Ejecuta `/bossmystrix debug report` para comprobar assets/estado general.
6. Si la instancia quedó en cuarentena y quieres reintentar su lógica, usa `/bossmystrix debug recover` cerca de ella.

## Cuarentena de errores

La lógica custom de `HydraEntity` está protegida. Si una excepción ocurre durante su tick custom:

- se registra la excepción;
- se genera un error ID;
- se guarda un reporte completo;
- se avisa a operadores/watchers en chat;
- solo esa Hydra pasa a `FAULTED` y su lógica custom queda pausada;
- no se repite la misma excepción todos los ticks;
- `/bossmystrix debug recover` permite reactivar esa instancia.

Esto **no pretende ocultar fallos**: pretende conservar el servidor vivo el tiempo suficiente para poder inspeccionarlos.

## Watch en chat

`/bossmystrix debug watch on` muestra eventos de gameplay de la Hydra al operador que lo activa, por ejemplo:

- adquisición/cambio de target;
- selección de ataque;
- mordidas y hits;
- tail swipe;
- stomp;
- flamethrower e impactos;
- corte de cabeza;
- ground crack;
- spawn/land de cabeza desprendida;
- recover y snapshots.

Para evitar spam a todos, estos eventos detallados solo van a watchers. Warnings y errores importantes se muestran a operadores según `settings.properties`.

## Configuración

`bossmystrix-debug/settings.properties`:

```properties
enabled=true
chat.errors=true
chat.warnings=true
verbose.events=true
performance.warn_ms=5.0
```

- `enabled`: habilita el stream de diagnóstico normal. Los errores críticos siguen intentando reportarse.
- `chat.errors`: muestra excepciones en chat a operadores/watchers.
- `chat.warnings`: muestra warnings de diagnóstico en chat.
- `verbose.events`: envía eventos detallados al logger normal además del archivo dedicado.
- `performance.warn_ms`: umbral para warnings de coste por tick; tienen rate-limit interno para evitar spam.

## Datos del port que el health check valida

- 8 variantes `hydra_heads_0..7.geo.json`.
- modelos de Hydra, cabeza desprendida y ground crack.
- animation files.
- animaciones críticas de ataques/death/head break.
- bones críticos de mandíbulas, targets, pies y cola.
- atlas de Hydra y glowmask.
- sonidos originales.
- 10 texturas/glyphs del lanzallamas.
- número de flame displays activos.
- vida/posición/head mask/fault state de Hydras cargadas.

## Nota sobre `logs/latest.log`

Minecraft/Fabric seguirá escribiendo su log global habitual en `logs/latest.log`. `bossmystrix-debug/` **no lo sustituye**: agrega una vista específica del boss para que no haya que buscar entre miles de líneas de otros mods.


## GeckoLib asset preflight

At diagnostics initialization, BossMystrix validates every Hydra `.geo.json` before normal server health checks.
The preflight specifically detects cubes with missing/null UV data, which GeckoLib 4.8.x cannot bake safely.
Reports are written to `bossmystrix-debug/reports/asset-preflight-YYYY-MM-DD_HH-mm-ss.txt`.
A healthy startup logs `ASSET_PREFLIGHT PASS`.

## R4 recoil test

The original pack uses MythicMobs `recoil` mechanics rather than a smooth camera-noise effect.
R4 reproduces the four-tick normal/big sequences by modifying the local player's view rotation.

Manual checks:

```mcfunction
/bossmystrix debug recoil small
/bossmystrix debug recoil big
```

Stand within 32 blocks of the nearest Hydra. `small` should be clearly visible; `big` should be a strong kick.

R4 performance warnings now include child sections such as `HydraCombatController.tick`,
`HydraEntity.repelNearby`, and `HydraEntity.tickStumpBleeding` so aggregate spikes can be localized.
