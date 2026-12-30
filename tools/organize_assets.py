"""Ordena assets/zenkai por familias y reescribe las referencias.

Los generadores de tools/ escriben en la raíz de textures/block, textures/item, textures/entity, sounds, geo y
animations: después de ejecutar uno, correr este script (es repetible) para llevar la salida a su carpeta.

    python tools/organize_assets.py          mueve y reescribe
    python tools/organize_assets.py --check  solo informa; sale con 1 si hay algo suelto o una referencia rota

Las reglas de block e item están repetidas en util/AssetPaths.java (datagen y render deducen la ruta por el id):
si se cambia una tabla, cambiar la otra.
"""
import json
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/zenkai"

# Orden significativo: gana la primera regla que encaja con el nombre (sin extensión).
BLOCK = [
    (r"^ki_(base|super|divine|legendary)_(still|flow)$", "fluids"),
    (r"(^|_)hfil_", "hfil"),
    (r"katchin", "katchin"),
    (r"^(stripped_)?ajisa_", "ajisa"),
    (r"^(stripped_)?mire_", "mire"),
    (r"^capsule_", "capsules"),
    (r"dragon_ball", "dragon_balls"),
    (r"^namek(ian)?_|_namek_crystal", "namek"),
    (r"^structural_concrete_", "concrete"),
    (r"sacred_stone", "sacred_stone"),
    (r"^saibaman_", "saibaman"),
    (r"^(energy_cable|fluid_pipe|item_pipe|energy_tank|creative_energy_tank|fluid_tank)", "transport"),
    (r"^(armor_fabricator|barrier_generator|crusher|energy_generator|imbuing_station|ki_infuser|ki_condenser|ki_refiner|ki_motor|"
     r"gravity_chamber|recovery_tank|transmission_beacon|ki_turret|lens_crystal|machine_monitor|upgrade_bench|"
     r"ki_containment_chamber)", "machines"),
    (r"", "misc"),
]
ITEM = [
    (r"katchin", "katchin"),
    (r"^armor_pattern|_template$", "templates"),
    (r"^(goku|vegeta|piccolo|saiyan_armor|frieza_force_armor|whis_robe|bills_robe|race|weighted)_", "armor"),
    (r"^capsule", "capsules"),
    (r"dragon_ball", "dragon_balls"),
    (r"_blood$", "blood"),
    (r"upgrade|^ki_tolerance_|^turret_module", "upgrades"),
    (r"_(bucket|bottle)$", "buckets"),
    (r"^namek_lens", "lenses"),
    (r"^scouter", "scouter"),
    (r"^senzu", "senzu"),
    (r"^training_", "training"),
    (r"circuit|^energy_|_crystal$", "materials"),
    (r"", "misc"),
]
ENTITY = [(r"^training_drone", "drone"), (r"^(aura_|ki_|mach_ring)", "vfx")]  # el resto son criaturas: se quedan
SOUNDS = [
    (r"^(machine|recovery_tank|upgrade_bench|chamber)_", "machines"),
    (r"^(hit\d|block\d|physical|black_flash|knockout)", "combat"),
    (r"^ki_", "ki"),
    (r"^rage_", "rage"),
    (r"^(transform_|detransform|aura_)", "transform"),
    (r"", "misc"),
]
GEO = [
    (r"^(all_dragon_balls|namek_all_dragon_balls|ki_containment_chamber|upgrade_bench)", "block"),
    (r"^(halo|scouter|weighted_)", "item"),
    (r"", "entity"),
]
ANIM = [
    (r"^(all_dragon_balls|namek_all_dragon_balls|ki_containment_chamber|upgrade_bench)", "block"),
    (r"^(freezer|oozaru|tail_loose)", "races"),
    (r"", "entity"),
]
# (carpeta bajo assets/zenkai, sufijos que se mueven, reglas)
TREES = [
    ("textures/block", (".png", ".png.mcmeta"), BLOCK),
    ("textures/item", (".png", ".png.mcmeta"), ITEM),
    ("textures/entity", (".png", ".png.mcmeta"), ENTITY),
    ("sounds", (".ogg",), SOUNDS),
    ("geo", (".geo.json",), GEO),
    ("animations", (".animation.json",), ANIM),
]


def family(rules, stem):
    for pattern, folder in rules:
        if re.search(pattern, stem):
            return folder
    return None


def stem_of(name, suffixes):
    for suffix in sorted(suffixes, key=len, reverse=True):
        if name.endswith(suffix):
            return name[: -len(suffix)], suffix
    return None, None


def pending():
    """Archivos sueltos en la raíz de un árbol que tienen carpeta asignada."""
    for tree, suffixes, rules in TREES:
        base = ASSETS / tree
        for path in sorted(base.glob("*")):
            if not path.is_file():
                continue
            stem, suffix = stem_of(path.name, suffixes)
            folder = family(rules, stem) if stem else None
            if folder:
                yield path, base / folder / path.name


def moved_names():
    """tree -> {nombre: carpeta} de lo que ya vive en su familia (sirve para arreglar referencias viejas)."""
    out = {}
    for tree, suffixes, rules in TREES:
        names = out.setdefault(tree, {})
        for folder in {f for _, f in rules}:
            for path in (ASSETS / tree / folder).glob("*"):
                stem, suffix = stem_of(path.name, suffixes)
                if stem and not suffix.endswith(".mcmeta"):
                    names[stem] = folder
    return out


FULL = {  # tree -> extensión de la ruta completa tal como se escribe en el código
    "textures/block": ".png", "textures/item": ".png", "textures/entity": ".png",
    "geo": ".geo.json", "animations": ".animation.json",
}
TEXTURES_OBJECT = re.compile(r'"textures"\s*:\s*\{[^{}]*\}')
SOUND_LIST = re.compile(r'"sounds"\s*:\s*\[[^\[\]]*\]')


def rewrite(text, path, names):
    for tree, ext in FULL.items():
        pattern = re.compile(re.escape(tree) + r"/([a-z0-9_]+)" + re.escape(ext))
        text = pattern.sub(
            lambda m: f"{tree}/{names[tree][m[1]]}/{m[1]}{ext}" if m[1] in names[tree] else m[0], text)
    if path.suffix == ".json" and ("models" in path.parts or "blockstates" in path.parts):
        def texture_refs(block):
            out = block[0]
            for kind in ("block", "item"):
                table = names[f"textures/{kind}"]
                out = re.sub(rf'"zenkai:{kind}/([a-z0-9_]+)"',
                             lambda m: f'"zenkai:{kind}/{table[m[1]]}/{m[1]}"' if m[1] in table else m[0], out)
            return out
        text = TEXTURES_OBJECT.sub(texture_refs, text)
    if path.name == "sounds.json":
        table = names["sounds"]
        text = SOUND_LIST.sub(lambda block: re.sub(
            r'"zenkai:([a-z0-9_]+)"',
            lambda m: f'"zenkai:{table[m[1]]}/{m[1]}"' if m[1] in table else m[0], block[0]), text)
    return text


def text_files():
    for base, patterns in (("src/main/resources", ("*.json",)), ("src/generated/resources", ("*.json",)),
                           ("src/main/java", ("*.java",)), ("src/main/templates", ("*.toml",)),
                           ("tools", ("*.py", "*.json"))):
        for pattern in patterns:
            for path in (ROOT / base).rglob(pattern):
                if path != Path(__file__).resolve() and ".cache" not in path.parts:
                    yield path


def broken():
    """Referencias de modelos, sonidos y rutas completas que no apuntan a ningún archivo."""
    out = []
    for base in ("src/main/resources", "src/generated/resources"):
        for path in (ROOT / base / "assets/zenkai").rglob("*.json"):
            text = path.read_text(encoding="utf-8-sig")
            for block in TEXTURES_OBJECT.findall(text) if "models" in path.parts else []:
                for kind, rest in re.findall(r'"zenkai:(block|item)/([a-z0-9_/]+)"', block):
                    if not (ASSETS / f"textures/{kind}/{rest}.png").exists():
                        out.append(f"{path.relative_to(ROOT)}: textura {kind}/{rest}")
            if path.name == "sounds.json":
                for block in SOUND_LIST.findall(text):
                    for rest in re.findall(r'"zenkai:([a-z0-9_/]+)"', block):
                        if not (ASSETS / f"sounds/{rest}.ogg").exists():
                            out.append(f"{path.relative_to(ROOT)}: sonido {rest}")
    full = re.compile(r'"(?:zenkai:)?((?:textures|geo|animations)/[a-z0-9_/]+\.(?:png|geo\.json|animation\.json))"')
    for path in (ROOT / "src/main/java").rglob("*.java"):
        for ref in full.findall(path.read_text(encoding="utf-8")):
            if ref.startswith(("textures/block/", "textures/item/", "textures/entity/")) and not (ASSETS / ref).exists():
                if not ref.startswith(("textures/entity/player/", "textures/item/empty_")):  # de vanilla
                    out.append(f"{path.relative_to(ROOT)}: {ref}")
    return out


def main():
    check = "--check" in sys.argv
    moves = list(pending())
    if check:
        problems = [f"suelto: {p.relative_to(ASSETS)} -> {d.parent.name}/" for p, d in moves] + broken()
        print("\n".join(problems) or "assets en orden")
        sys.exit(1 if problems else 0)
    for source, target in moves:
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(source, target)  # si ya existe, gana la versión recién generada
    names = moved_names()
    changed = 0
    for path in text_files():
        raw = path.read_bytes()
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError:
            continue
        new = rewrite(text, path, names)
        if new != text:
            path.write_bytes(new.encode("utf-8"))  # bytes: no toca los finales de línea
            changed += 1
    print(f"movidos {len(moves)}, archivos reescritos {changed}")


if __name__ == "__main__":
    main()
