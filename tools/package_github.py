"""Build the public source archive and player downloads. Run after Gradle build."""
from __future__ import annotations

from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
PROJECT = "HikaQ-Vehicles"
MODEL = "assets/j35a/models/entity/j35a_airframe.obj"
FILES = (
    ".gitattributes", ".gitignore", "README.md", "README_EN.md", "ASSET-NOTICE.md", "LICENSE",
    "build.gradle", "gradle.properties", "settings.gradle", "gradlew", "gradlew.bat",
    "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties",
    "docs/development.md", "docs/player-guide.md", "docs/player-guide.en.md",
    "docs/branding/cover.png", "docs/screenshots/runway.png", "docs/screenshots/cockpit.png",
    "docs/screenshots/loop.png", "assets-source/branding/hikaq.png", "assets-source/branding/j35a.png",
    "assets-source/j35a.blend", "assets-source/model_manifest.json", "src/main/resources/" + MODEL,
    "tools/BuildIcons.java", "tools/AircraftFinishMaps.java", "tools/CockpitKeyAtlas.java", "tools/BayFinishAtlas.java",
    "tools/TouchdownMask.java", "tools/build_aircraft.py", "tools/build_flight_effect_textures.py",
    "tools/build_smoke.py", "tools/build_wing_condensation_profile.py", "tools/refresh_aircraft_paint.py",
    "tools/requirements-assets.txt", "tools/package_github.py",
)
REPORTS = (
    "aft_skin", "bay_seams", "canopy_fit", "cowl_junction", "fin_fit", "inlet_finish",
    "inlet_rebuild", "pilot_seat", "skin_junctions", "tail_finish", "topology_cleanup", "upper_rim",
)
RESOURCE_TYPES = {".fsh", ".vsh", ".json", ".png", ".mcmeta", ".mtl", ".ogg"}


def public_files(root: Path):
    """Only include the mod, its build inputs, tests, asset sources, and public docs."""
    names = set(FILES)
    names.update(f"assets-source/{name}.json" for name in REPORTS)
    for pattern in ("src/main/java/**/*.java", "src/client/java/**/*.java",
                    "tests/*Checks.java", "tools/aircraft_*.py"):
        names.update(p.relative_to(root).as_posix() for p in root.glob(pattern))
    for src in ("main", "client"):
        for p in (root / "src" / src / "resources").rglob("*"):
            if p.suffix in RESOURCE_TYPES and p.is_file():
                names.add(p.relative_to(root).as_posix())
    for name in sorted(names):
        path = root / name
        if not path.is_file() or path.resolve() != path or any(
            part.startswith(".") for part in path.relative_to(root).parts[:-1]
        ):
            raise ValueError(f"Missing or unsafe source path: {name}")
        yield name, path


def add_file(archive: ZipFile, name: str, data: bytes):
    # Use stable timestamps and store the Unix executable bit even on Windows.
    info = ZipInfo(name)
    info.create_system = 3
    info.external_attr = (0o100755 if name.endswith("/gradlew") else 0o100644) << 16
    archive.writestr(info, data, compress_type=ZIP_DEFLATED)


def write_source_zip(root: Path, target: Path):
    files = list(public_files(root.resolve()))
    with ZipFile(target, "w") as archive:
        for name, path in files:
            data = path.read_bytes()
            if name == ".gitignore":
                # Keep local workspace names out of the public repository.
                data = data.partition(b"# Local workspace only")[0].rstrip() + b"\n"
            # Match the checkout rules in .gitattributes on all platforms.
            if "/resources/" not in name and path.suffix not in {".png", ".jar", ".blend"}:
                data = data.replace(b"\r\n", b"\n")
                if path.suffix == ".bat":
                    data = data.replace(b"\n", b"\r\n")
            add_file(archive, f"{PROJECT}/{name}", data)


def main():
    props = (ROOT / "gradle.properties").read_text(encoding="utf-8")
    version = re.search(r"^version=([a-zA-Z0-9._+-]+)$", props, re.MULTILINE)[1]
    jar = ROOT / "build/libs" / f"j35a-{version}.jar"
    if not jar.is_file():
        raise SystemExit(f"Run Gradle build first. Missing {jar.name}.")
    with ZipFile(jar) as archive:
        meta = json.loads(archive.read("fabric.mod.json"))
        if (meta["id"], meta["version"], meta["license"]) != ("j35a", version, "CC-BY-NC-4.0"):
            raise ValueError("Unexpected mod ID, version or license")
        if archive.read("LICENSE_j35a") != (ROOT / "LICENSE").read_bytes():
            raise ValueError("Rebuild after updating LICENSE")
        resources = ROOT / "src/main/resources"
        descriptor = (resources / "fabric.mod.json").read_text(encoding="utf-8")
        if meta != json.loads(descriptor.replace("${version}", version)):
            raise ValueError("Rebuild after updating fabric.mod.json")
        # Check every shipped asset, including both localizations and the optional
        # mixin configs. Stream the mesh instead of holding two copies in memory.
        for name, path in public_files(ROOT):
            if not path.is_relative_to(resources) or path.name == "fabric.mod.json":
                continue
            with path.open("rb") as source, archive.open(path.relative_to(resources).as_posix()) as packed:
                while True:
                    block = source.read(1024 * 1024)
                    if packed.read(1024 * 1024) != block:
                        raise ValueError(f"Rebuild after updating {name}")
                    if not block:
                        break
        bank = "assets/j35a/sounds.json"
        entries = json.loads(archive.read(bank))
        for event in entries.values():
            for clip in event["sounds"]:
                archive.getinfo("assets/j35a/sounds/" + clip["name"].split(":")[1] + ".ogg")
        zh, en = (json.loads(archive.read(f"assets/j35a/lang/{locale}.json"))
                  for locale in ("zh_cn", "en_us"))
        if zh.keys() != en.keys() or any(zh[k].count("%s") != en[k].count("%s") for k in zh):
            raise ValueError("Check translation keys and placeholders in zh_cn and en_us")
        for event in entries.values():
            if "subtitle" in event and event["subtitle"] not in en:
                raise ValueError(f'Missing subtitle {event["subtitle"]}')

    out = ROOT / "release/github/downloads"
    out.mkdir(parents=True, exist_ok=True)
    base = f"{PROJECT}-{version}"
    binary = out / f"{base}.jar"
    player = out / f"{base}-mod.zip"
    source = out / f"{base}-source.zip"
    guides = {"README.md": "docs/player-guide.md", "README_EN.md": "docs/player-guide.en.md"}
    for guide in guides.values():
        if binary.name not in (ROOT / guide).read_text(encoding="utf-8"):
            raise ValueError(f"Update the release name in {guide}")
    write_source_zip(ROOT, source)
    shutil.copyfile(jar, binary)
    with ZipFile(player, "w") as archive:
        add_file(archive, binary.name, binary.read_bytes())
        for name, path in {**guides, "LICENSE": "LICENSE", "ASSET-NOTICE.md": "ASSET-NOTICE.md"}.items():
            add_file(archive, name, (ROOT / path).read_bytes().replace(b"\r\n", b"\n"))
    checksums = "".join(
        f"{sha256(file.read_bytes()).hexdigest()}  {file.name}\n" for file in (binary, player, source)
    )
    (out / "SHA256SUMS").write_bytes(checksums.encode("ascii"))
    print(out)
    print(checksums, end="")


if __name__ == "__main__":
    main()
