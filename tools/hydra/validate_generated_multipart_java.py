#!/usr/bin/env python3
"""R13 javac smoke-test for generated multipart hitbox sources.

Compiles the generated data classes directly and compiles the lightweight facade against tiny Mth/Vec3
stubs. This catches Java's 65,535-byte method/<clinit> limit without needing Fabric or Loom.
"""
from __future__ import annotations
import pathlib, shutil, subprocess, tempfile, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
DATA_DIR = ROOT / 'src/main/java/com/bossmystrix/hydra/generated/multipart'
FACADE = ROOT / 'src/main/java/com/bossmystrix/hydra/generated/GeneratedMultipartHitboxes.java'
JAVAC = shutil.which('javac')

if not JAVAC:
    print('SKIP: javac not found on PATH')
    sys.exit(0)

data = sorted(DATA_DIR.glob('GeneratedMultipartData*.java'))
if len(data) != 36:
    raise SystemExit(f'FAIL: expected 36 generated data classes, found {len(data)}')

with tempfile.TemporaryDirectory(prefix='bossmystrix-r13-javac-') as td:
    td = pathlib.Path(td)
    src = td/'src'; out = td/'out'
    (src/'net/minecraft/util').mkdir(parents=True)
    (src/'net/minecraft/world/phys').mkdir(parents=True)
    out.mkdir()
    (src/'net/minecraft/util/Mth.java').write_text(
        'package net.minecraft.util; public final class Mth {'
        ' public static int clamp(int v,int min,int max){return Math.max(min,Math.min(max,v));} }',
        encoding='utf-8')
    (src/'net/minecraft/world/phys/Vec3.java').write_text(
        'package net.minecraft.world.phys; public record Vec3(double x,double y,double z) {}',
        encoding='utf-8')
    cmd=[JAVAC,'-d',str(out),str(src/'net/minecraft/util/Mth.java'),str(src/'net/minecraft/world/phys/Vec3.java'),
         *map(str,data),str(FACADE)]
    proc=subprocess.run(cmd,text=True,capture_output=True)
    if proc.returncode:
        print(proc.stdout)
        print(proc.stderr,file=sys.stderr)
        raise SystemExit('FAIL: javac rejected generated multipart sources')
    classes=list((out/'com/bossmystrix/hydra/generated').rglob('*.class'))
    facade=out/'com/bossmystrix/hydra/generated/GeneratedMultipartHitboxes.class'
    largest=max((p.stat().st_size,p.name) for p in classes)
    print('PASS: generated multipart Java compiles without code-too-large errors')
    print(f'  data classes: {len(data)}')
    print(f'  facade class bytes: {facade.stat().st_size}')
    print(f'  largest generated class: {largest[1]} ({largest[0]} bytes)')
