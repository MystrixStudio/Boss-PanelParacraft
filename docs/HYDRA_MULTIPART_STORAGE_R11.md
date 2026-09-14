# Hydra multipart generated-data storage (R11)

R10 correctly reconstructed 26 ModelEngine `ob_*` helper hitboxes, but generated all sampled
animation coordinates into one Java class. Java compiles field initializers into `<clinit>`, which
has the same 65,535-byte bytecode ceiling as any other method.

R11 uses a facade + split clip data layout:

- `GeneratedMultipartHitboxes` contains only selection/indexing logic.
- `generated.multipart.GeneratedMultipartData*` classes contain one clip each.
- Runtime calls are unchanged: `GeneratedMultipartHitboxes.head(...)` and `.tail(...)`.
- No dynamic filesystem I/O is introduced; all data remains compiled into the mod JAR.
- The split is deterministic and recreated by `tools/hydra/generate_multipart_hitboxes.py`.

This avoids the JVM method-size limit without reducing sampling density or hitbox fidelity.
