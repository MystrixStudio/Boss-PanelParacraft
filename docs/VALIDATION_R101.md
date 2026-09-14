# Validación R101 — Thunder Raid

Fecha de validación: 2026-09-06.

- `./gradlew build` terminó con `BUILD SUCCESSFUL` para Minecraft 1.21.1. Se compilaron Java, Kotlin, cliente, se remapeó el JAR y se ejecutó el empaquetado de Fabric.
- `tools/dragon/run_r101_checks.py` terminó con `PASS 20047 assertions` y `PASS: 12 distinct valid Blockbench geometries, 237 nondegenerate cuboids.`
- La prueba de selección ejecutó 20.000 selecciones en 330,88 ms en esta máquina. Es una prueba de corrección y microbenchmark, no una medición de TPS con 150 clientes.
- `unzip -t build/libs/bossmystrix-1.0.1-r101.jar` terminó sin errores.
- Se verificaron los 12 archivos `.geo.json`, el shader `thunder_energy_fx.fsh`, los payloads de red y las clases del raid dentro del JAR.
- El shader pasó la validación sintáctica con `glslangValidator` usando perfil fragment `#version 330 core`.

La configuración entregada limita el director de raid a 150 participantes elegibles y mantiene las colas y luces acotadas. Falta una prueba de carga con clientes reales, mapa, distancia de render y modpack del servidor objetivo para medir TPS/FPS del evento completo.
