"""`import asset_shim` en un generador: sus rutas planas de assets siguen valiendo con los assets ordenados.

Cada apertura (o `exists`) de `assets/zenkai/<árbol>/<archivo>` se redirige a la carpeta de familia que dicta
organize_assets.py, y al terminar el script se arreglan las referencias que haya escrito en la forma antigua.
No cubre `glob`/`listdir` sobre esos árboles.
"""
import atexit
import builtins
import io
import os
import sys

import organize_assets as org

_open, _exists, _isfile = io.open, os.path.exists, os.path.isfile
_TREES = {os.path.normcase(str(org.ASSETS / tree)): (suffixes, rules) for tree, suffixes, rules in org.TREES}


def resolve(path):
    if isinstance(path, int):
        return path
    text = os.fsdecode(path)
    full = os.path.abspath(text)
    entry = _TREES.get(os.path.normcase(os.path.dirname(full)))
    if entry is None:
        return path
    name = os.path.basename(full)
    stem, _ = org.stem_of(name, entry[0])
    folder = org.family(entry[1], stem) if stem else None
    if folder is None:
        return path
    target = os.path.join(os.path.dirname(full), folder)
    os.makedirs(target, exist_ok=True)
    return os.path.join(target, name)


def _patched_open(file, *args, **kwargs):
    return _open(resolve(file), *args, **kwargs)


def _finish():
    argv, sys.argv = sys.argv, sys.argv[:1]  # que un --check del generador no cambie lo que hace main()
    try:
        org.main()
    finally:
        sys.argv = argv


builtins.open = io.open = _patched_open
os.path.exists = lambda p: _exists(resolve(p))
os.path.isfile = lambda p: _isfile(resolve(p))
atexit.register(_finish)
