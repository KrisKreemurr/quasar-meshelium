#!/usr/bin/env python3
"""Quasar MC: fail the build if Java code calls OpenGL directly.

Minecraft 26.x renders with Vulkan. A raw OpenGL call only "works" when some OpenGL context happens to be current
on the thread (on most PCs NeoForge's loading screen leaves one); without one, LWJGL aborts the whole JVM with
"No context is current" and no crash report (Jurassic's Figura crash, 2026-12-09). Render through Minecraft's
pipelines instead, or guard the call (Figura: UIHelper.glAvailable()) and add the file to the allow list.

Usage: check_no_raw_gl.py <source root> [allowed file suffix ...]
"""
import os, re, sys

PATTERN = re.compile(r"\bGlStateManager\s*\.\s*_?\w+\s*\(|\bGL(?:11|12|13|14|15|20|21|30|31|32|33|40|41|42|43|44|45|46)C?\s*\.\s*gl\w+\s*\(")
SKIP_DIRS = ("/test/", "/gametest/", "/parked/", "/sodium/")

def strip(src):
    out, i, n = [], 0, len(src)
    while i < n:
        c = src[i]
        if src.startswith("//", i):
            j = src.find("\n", i); j = n if j < 0 else j
            i = j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2); j = n if j < 0 else j + 2
            out.append("\n" * src.count("\n", i, j)); i = j
        elif c == '"':
            j = i + 1
            while j < n and src[j] != '"':
                j += 2 if src[j] == "\\" else 1
            out.append('""'); i = j + 1
        else:
            out.append(c); i += 1
    return "".join(out)

root, allowed = sys.argv[1], tuple(sys.argv[2:])
bad = 0
for d, _, files in os.walk(root):
    p = d.replace("\\", "/") + "/"
    if any(s in p for s in SKIP_DIRS):
        continue
    for f in files:
        if not f.endswith(".java"):
            continue
        path = os.path.join(d, f).replace("\\", "/")
        if allowed and path.endswith(allowed):
            continue
        with open(path, encoding="utf-8", errors="replace") as fh:
            code = strip(fh.read())
        for no, line in enumerate(code.split("\n"), 1):
            # guarded on the same line (Figura: `if (UIHelper.glAvailable()) GlStateManager...`)
            if PATTERN.search(line) and "glAvailable" not in line and "quasarGl" not in line:
                print(f"::error file={path},line={no}::Raw OpenGL call on a Vulkan renderer (aborts the JVM without a GL context): {line.strip()}")
                bad += 1
if bad:
    print(f"{bad} raw OpenGL call(s). See the docstring of tools/check_no_raw_gl.py.")
    sys.exit(1)
print("No raw OpenGL calls.")
