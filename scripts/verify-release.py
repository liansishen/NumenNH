#!/usr/bin/env python3
"""Release artifact compliance and structural verifier for NumenNH.

Uses only the Python 3 standard library so it runs identically on Windows and
Linux CI runners.
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sys
import zipfile

EXCLUDED_SUFFIXES = ("-dev.jar", "-sources.jar", "-api.jar", "-javadoc.jar")

THIRD_PARTY_FILES = [
    "Apache-2.0.txt",
    "BSD-2-Clause-Zentus.txt",
    "BSD-2-Clause-commonmark.txt",
    "ISC-lucide.txt",
    "MIT-gtnh-examplemod.txt",
    "MIT-models-dev.txt",
    "MIT-slf4j.txt",
]

EXPECTED_MAIN_CLASSES = [
    "com/liansishen/numen/NumenMod.class",
    "com/liansishen/numen/Tags.class",
    "com/liansishen/lua/LuaSandbox.class",
    "com/liansishen/numen/shaded/gson/JsonObject.class",
    "com/liansishen/numen/shaded/slf4j/Logger.class",
    "com/liansishen/numen/logging/Log4j2Slf4jProvider.class",
]

PLATFORM_SERVICES = [
    "IBlockCapabilityReader",
    "IBoatPhysics",
    "IEntityPairing",
    "INetworkChannel",
    "INumenConfig",
    "IPermissions",
    "IPlatformHelper",
]

FORBIDDEN_DEV_MOD_PREFIXES = (
    "gregtech/",
    "codechicken/",
    "tconstruct/",
    "com/gtnewhorizons/angelica/",
    "forestry/",
    "com/gtnewhorizon/cropsnh/",
    "thaumcraft/",
    "thaumic/tinkerer/",
    "dev/rndmorris/salisarcana/",
    "com/gtnewhorizons/aspectrecipeindex/",
)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_lgpl_text(zf: zipfile.ZipFile, errors: list[str], label: str) -> None:
    if "LICENSE" not in zf.namelist():
        errors.append(f"{label}: missing LICENSE")
        return
    text = zf.read("LICENSE").decode("utf-8", errors="replace")
    if "GNU LESSER GENERAL PUBLIC LICENSE" not in text or "Version 3" not in text:
        errors.append(f"{label}: LICENSE is not GNU LGPL Version 3")


def find_artifacts(libs_dir: Path) -> tuple[Path, Path, Path | None]:
    if not libs_dir.is_dir():
        raise RuntimeError(f"Libs directory does not exist: {libs_dir}")
    candidates = [
        p for p in libs_dir.glob("*.jar")
        if p.is_file() and not p.name.endswith(EXCLUDED_SUFFIXES)
    ]
    if not candidates:
        raise RuntimeError(f"No main release JAR found in {libs_dir}")
    main_jar = max(candidates, key=lambda p: p.stat().st_mtime)
    base_name = main_jar.name[:-4]
    sources_jar = libs_dir / f"{base_name}-sources.jar"
    if not sources_jar.is_file():
        raise RuntimeError(f"Matching sources JAR not found: {sources_jar}")
    dev_jar = libs_dir / f"{base_name}-dev.jar"
    return main_jar, sources_jar, dev_jar if dev_jar.is_file() else None


def verify_main_jar(main_jar: Path, errors: list[str]) -> None:
    label = main_jar.name
    with zipfile.ZipFile(main_jar, "r") as zf:
        names = set(zf.namelist())
        verify_lgpl_text(zf, errors, label)

        required_entries = [
            "LICENSE_numen-lua",
            "licenses/GPL-3.0.txt",
            "licenses/ASSETS.txt",
            "licenses/THIRD-PARTY.txt",
            "META-INF/third-party/THIRD-PARTY.txt",
            *[f"META-INF/third-party/{f}" for f in THIRD_PARTY_FILES],
            "numen.png",
            "numen_mcp_icon.png",
            "mcmod.info",
        ]
        for entry in required_entries:
            if entry not in names:
                errors.append(f"{label}: missing required entry {entry}")

        for cls in EXPECTED_MAIN_CLASSES:
            if cls not in names:
                errors.append(f"{label}: missing expected class {cls}")

        slf4j_spi = "META-INF/services/com.liansishen.numen.shaded.slf4j.spi.SLF4JServiceProvider"
        if slf4j_spi not in names:
            errors.append(f"{label}: missing relocated SLF4J SPI {slf4j_spi}")
        else:
            impl = zf.read(slf4j_spi).decode("utf-8").strip()
            expected_impl = "com.liansishen.numen.logging.Log4j2Slf4jProvider"
            if impl != expected_impl:
                errors.append(f"{label}: SLF4J SPI impl mismatch: {impl!r} != {expected_impl!r}")

        for svc in PLATFORM_SERVICES:
            entry = f"META-INF/services/com.liansishen.numen.api.platform.services.{svc}"
            if entry not in names:
                errors.append(f"{label}: missing platform SPI {entry}")
            else:
                impl = zf.read(entry).decode("utf-8").strip()
                if not impl.startswith("com.liansishen.numen.api.platform.forge."):
                    errors.append(f"{label}: unexpected impl for {svc}: {impl!r}")

        if "mixins.numennh.json" not in names:
            errors.append(f"{label}: missing mixins.numennh.json")
        else:
            cfg = json.loads(zf.read("mixins.numennh.json").decode("utf-8"))
            if cfg.get("package") != "com.liansishen.numen.mixin":
                errors.append(f"{label}: unexpected mixin package {cfg.get('package')!r}")

        if "mixins.numennh.refmap.json" not in names:
            errors.append(f"{label}: missing mixins.numennh.refmap.json")
        else:
            refmap = zf.read("mixins.numennh.refmap.json").decode("utf-8")
            if "com/liansishen/numen/mixin/" not in refmap:
                errors.append(f"{label}: refmap missing com/liansishen/numen/mixin/ mappings")
            if "com/dwinovo/" in refmap or "com/hepdd/" in refmap:
                errors.append(f"{label}: refmap contains old package mappings")

        svg_icons = [n for n in names if n.startswith("assets/numennh/icons/") and n.endswith(".svg")]
        if len(svg_icons) != 67:
            errors.append(f"{label}: expected 67 SVG icons, got {len(svg_icons)}")

        if "mcmod.info" in names:
            mcmod = zf.read("mcmod.info").decode("utf-8", errors="replace")
            if "hepdd" in mcmod.lower():
                errors.append(f"{label}: mcmod.info still references hepdd")

        old_pkg = sorted(n for n in names if "com/dwinovo/" in n or "com/hepdd/" in n)
        if old_pkg:
            errors.append(f"{label}: contains old package entries ({len(old_pkg)}): {old_pkg[:5]}")

        docs_entries = sorted(n for n in names if n.startswith("docs/"))
        if docs_entries:
            errors.append(f"{label}: must not bundle docs/ ({len(docs_entries)}): {docs_entries[:5]}")

        dev_mod_entries = sorted(
            n for n in names if n.startswith(FORBIDDEN_DEV_MOD_PREFIXES)
        )
        if dev_mod_entries:
            errors.append(
                f"{label}: contains dev-only mod entries ({len(dev_mod_entries)}): {dev_mod_entries[:5]}"
            )


def verify_sources_jar(sources_jar: Path, errors: list[str]) -> None:
    label = sources_jar.name
    with zipfile.ZipFile(sources_jar, "r") as zf:
        names = set(zf.namelist())
        verify_lgpl_text(zf, errors, label)

        required_entries = [
            "licenses/GPL-3.0.txt",
            "licenses/ASSETS.txt",
            "licenses/THIRD-PARTY.txt",
            *[f"licenses/third-party/{f}" for f in THIRD_PARTY_FILES],
        ]
        for entry in required_entries:
            if entry not in names:
                errors.append(f"{label}: missing required license entry {entry}")

        old_pkg = sorted(n for n in names if "com/dwinovo/" in n or "com/hepdd/" in n)
        if old_pkg:
            errors.append(f"{label}: contains old package entries ({len(old_pkg)}): {old_pkg[:5]}")

        docs_entries = sorted(n for n in names if n.startswith("docs/"))
        if docs_entries:
            errors.append(f"{label}: must not bundle docs/ ({len(docs_entries)}): {docs_entries[:5]}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify NumenNH release artifacts.")
    parser.add_argument("--libs-dir", type=Path, default=Path("build/libs"))
    parser.add_argument("--require-clean-version", action="store_true")
    parser.add_argument("--write-checksums", type=Path, default=None)
    parser.add_argument("--github-output", type=Path, default=None)
    args = parser.parse_args()

    main_jar, sources_jar, dev_jar = find_artifacts(args.libs_dir)
    print(f"Main JAR   : {main_jar} ({main_jar.stat().st_size} bytes)")
    print(f"Sources JAR: {sources_jar} ({sources_jar.stat().st_size} bytes)")
    if dev_jar:
        print(f"Dev JAR    : {dev_jar} ({dev_jar.stat().st_size} bytes)")

    errors: list[str] = []
    if args.require_clean_version:
        for jar in (main_jar, sources_jar):
            if "-dirty" in jar.name:
                errors.append(f"Release artifact version must not be dirty: {jar.name}")

    verify_main_jar(main_jar, errors)
    verify_sources_jar(sources_jar, errors)

    if errors:
        print("Release verification FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    if args.write_checksums is not None:
        args.write_checksums.parent.mkdir(parents=True, exist_ok=True)
        lines = [
            f"{sha256_file(main_jar)}  {main_jar.name}",
            f"{sha256_file(sources_jar)}  {sources_jar.name}",
        ]
        args.write_checksums.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
        print(f"Wrote checksums: {args.write_checksums}")

    if args.github_output is not None:
        out_lines = [
            f"main_jar={main_jar.as_posix()}",
            f"sources_jar={sources_jar.as_posix()}",
            f"dev_jar={dev_jar.as_posix() if dev_jar else ''}",
            f"main_jar_name={main_jar.name}",
            f"sources_jar_name={sources_jar.name}",
        ]
        with args.github_output.open("a", encoding="utf-8", newline="\n") as f:
            f.write("\n".join(out_lines) + "\n")

    print("All release verification checks PASSED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
