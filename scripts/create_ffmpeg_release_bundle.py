#!/usr/bin/env python3
"""Create the matching FFmpeg runtime/source bundle attached to desktop releases."""

from __future__ import annotations

import argparse
import hashlib
import shutil
import subprocess
import tarfile
import tempfile
import tomllib
import urllib.request
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FFMPEG_SOURCE_SHA256 = "733984395e0dbbe5c046abda2dc49a5544e7e0e1e2366bba849222ae9e3a03b1"
JAVACPP_PRESETS_VERSION = "1.5.12"
JAVACPP_PRESETS_COMMIT = "a8dfe2165e03e69fcc3afd1ea1483ce4a0aa9c34"
RELEASE_PLATFORMS = ("windows-x86_64", "linux-x86_64", "macosx-arm64")


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(url: str, destination: Path) -> None:
    request = urllib.request.Request(url, headers={"User-Agent": "HealthCoach release asset builder"})
    with urllib.request.urlopen(request, timeout=120) as response, destination.open("wb") as output:
        shutil.copyfileobj(response, output)


def is_runtime_library(entry: str, platform: str) -> bool:
    prefix = f"org/bytedeco/ffmpeg/{platform}/"
    if not entry.startswith(prefix):
        return False
    name = Path(entry).name.lower()
    if name.startswith(("libjni", "jni")):
        return False
    return name.endswith((".dll", ".dylib")) or ".so" in name


def make_preset_source_archive(work_dir: Path, javacpp_version: str) -> tuple[Path, str]:
    repository = work_dir / "javacpp-presets"
    subprocess.run(
        [
            "git",
            "clone",
            "--depth",
            "1",
            "--filter=blob:none",
            "--no-checkout",
            "--branch",
            javacpp_version,
            "https://github.com/bytedeco/javacpp-presets.git",
            str(repository),
        ],
        check=True,
    )
    subprocess.run(["git", "-C", str(repository), "sparse-checkout", "init", "--no-cone"], check=True)
    subprocess.run(
        [
            "git",
            "-C",
            str(repository),
            "sparse-checkout",
            "set",
            "/cppbuild.sh",
            "/pom.xml",
            "/ffmpeg/",
        ],
        check=True,
    )
    subprocess.run(["git", "-C", str(repository), "checkout", javacpp_version], check=True)
    revision = subprocess.check_output(
        ["git", "-C", str(repository), "rev-parse", "HEAD"], text=True
    ).strip()
    if javacpp_version != JAVACPP_PRESETS_VERSION or revision != JAVACPP_PRESETS_COMMIT:
        raise RuntimeError(
            "The Bytedeco source pin changed. Review the matching source/configuration and update "
            "JAVACPP_PRESETS_VERSION and JAVACPP_PRESETS_COMMIT before generating release bundles."
        )
    archive = work_dir / f"javacpp-presets-{javacpp_version}-ffmpeg-build-source.tar.gz"
    subprocess.run(
        [
            "git",
            "-C",
            str(repository),
            "archive",
            "--format=tar.gz",
            f"--output={archive}",
            "HEAD",
            "cppbuild.sh",
            "pom.xml",
            "ffmpeg",
        ],
        check=True,
    )
    return archive, revision


def build_info(
    release_version: str,
    ffmpeg_source_sha: str,
    javacpp_version: str,
    preset_revision: str,
    ffmpeg_preset_version: str,
    ffmpeg_source_version: str,
    javacpp_artifacts: dict[str, tuple[str, str]],
    ffmpeg_artifacts: dict[str, tuple[str, str]],
) -> str:
    lines = [
        f"HealthCoach {release_version} desktop FFmpeg library bundle",
        "",
        f"FFmpeg source: https://ffmpeg.org/releases/ffmpeg-{ffmpeg_source_version}.tar.xz",
        f"FFmpeg source SHA-256: {ffmpeg_source_sha}",
        f"Bytedeco JavaCPP Presets tag: {javacpp_version}",
        f"Bytedeco JavaCPP Presets commit: {preset_revision}",
        f"JavaCPP version: {javacpp_version}",
        f"FFmpeg preset artifact version: {ffmpeg_preset_version}",
        "",
        "The runtime libraries below are copied from these exact Maven classifier artifacts:",
    ]
    for platform in RELEASE_PLATFORMS:
        javacpp_name, javacpp_sha = javacpp_artifacts[platform]
        ffmpeg_name, ffmpeg_sha = ffmpeg_artifacts[platform]
        lines.extend(
            [
                f"  {platform}:",
                f"    org.bytedeco:javacpp:{javacpp_version}:{platform}  SHA-256 {javacpp_sha}  ({javacpp_name})",
                f"    org.bytedeco:ffmpeg:{ffmpeg_preset_version}:{platform}  SHA-256 {ffmpeg_sha}  ({ffmpeg_name})",
            ]
        )
    lines.extend(
        [
            "",
            "The Bytedeco build scripts and patches are inside the included source/javacpp-presets-*-ffmpeg-build-source.tar.gz archive.",
            "They define the build configuration and third-party source downloads used by this preset release.",
            "The standalone FFmpeg source archive is included under source/ffmpeg-<version>.tar.xz.",
            "Use README.md at the bundle root and the ffmpeg/README.md inside the Bytedeco source archive.",
            "",
        ]
    )
    return "\n".join(lines)


def create_bundle(release_version: str, output_dir: Path) -> Path:
    version_catalog = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text(encoding="utf-8"))
    versions = version_catalog["versions"]
    javacpp_version = versions["javacpp"]
    ffmpeg_version = versions["ffmpeg"]
    ffmpeg_source_version = ffmpeg_version.split("-", maxsplit=1)[0]
    output_dir.mkdir(parents=True, exist_ok=True)
    archive_path = output_dir / f"HealthCoach-{release_version}-ffmpeg-library-bundle.zip"

    with tempfile.TemporaryDirectory(prefix=".ffmpeg-bundle-", dir=output_dir) as temporary_directory:
        work_dir = Path(temporary_directory)
        bundle_root = work_dir / "bundle"
        (bundle_root / "runtime").mkdir(parents=True)
        (bundle_root / "source").mkdir()
        (bundle_root / "licenses").mkdir()

        ffmpeg_source = bundle_root / "source" / f"ffmpeg-{ffmpeg_source_version}.tar.xz"
        download(f"https://ffmpeg.org/releases/ffmpeg-{ffmpeg_source_version}.tar.xz", ffmpeg_source)
        ffmpeg_source_sha = sha256_file(ffmpeg_source)
        if ffmpeg_source_sha != FFMPEG_SOURCE_SHA256:
            raise RuntimeError(
                f"FFmpeg source checksum mismatch: expected {FFMPEG_SOURCE_SHA256}, got {ffmpeg_source_sha}"
            )

        preset_source_archive, preset_revision = make_preset_source_archive(work_dir, javacpp_version)
        shutil.copy2(preset_source_archive, bundle_root / "source" / preset_source_archive.name)
        with tarfile.open(ffmpeg_source, mode="r:xz") as source_tar:
            license_member = next(
                member for member in source_tar.getmembers() if member.name.endswith("/COPYING.LGPLv2.1")
            )
            license_stream = source_tar.extractfile(license_member)
            if license_stream is None:
                raise RuntimeError("The FFmpeg source archive does not contain its LGPL license text")
            (bundle_root / "licenses" / "FFmpeg-COPYING.LGPLv2.1").write_bytes(license_stream.read())

        shutil.copy2(ROOT / "OPEN_SOURCE_LICENSES.txt", bundle_root / "OPEN_SOURCE_LICENSES.txt")
        shutil.copy2(
            ROOT / "docs/desktop-ffmpeg-library-replacement.md",
            bundle_root / "README.md",
        )

        javacpp_artifacts: dict[str, tuple[str, str]] = {}
        ffmpeg_artifacts: dict[str, tuple[str, str]] = {}
        for platform in RELEASE_PLATFORMS:
            for artifact, version, records in (
                ("javacpp", javacpp_version, javacpp_artifacts),
                ("ffmpeg", ffmpeg_version, ffmpeg_artifacts),
            ):
                artifact_name = f"{artifact}-{version}-{platform}.jar"
                artifact_path = work_dir / artifact_name
                artifact_url = (
                    f"https://repo.maven.apache.org/maven2/org/bytedeco/{artifact}/{version}/{artifact_name}"
                )
                download(artifact_url, artifact_path)
                records[platform] = (artifact_name, sha256_file(artifact_path))

                if artifact != "ffmpeg":
                    continue
                runtime_directory = bundle_root / "runtime" / platform
                runtime_directory.mkdir(parents=True)
                with zipfile.ZipFile(artifact_path) as classifier_jar:
                    runtime_entries = [
                        name for name in classifier_jar.namelist() if is_runtime_library(name, platform)
                    ]
                    if not runtime_entries:
                        raise RuntimeError(f"No FFmpeg shared libraries found in {artifact_name}")
                    for entry in runtime_entries:
                        destination = runtime_directory / Path(entry).name
                        if destination.exists():
                            raise RuntimeError(f"Duplicate native library filename in {artifact_name}: {destination.name}")
                        destination.write_bytes(classifier_jar.read(entry))

        (bundle_root / "BUILD-INFO.txt").write_text(
            build_info(
                release_version,
                ffmpeg_source_sha,
                javacpp_version,
                preset_revision,
                ffmpeg_version,
                ffmpeg_source_version,
                javacpp_artifacts,
                ffmpeg_artifacts,
            ),
            encoding="utf-8",
        )
        checksum_lines = []
        for file_path in sorted(path for path in bundle_root.rglob("*") if path.is_file()):
            checksum_lines.append(f"{sha256_file(file_path)}  {file_path.relative_to(bundle_root).as_posix()}")
        (bundle_root / "SHA256SUMS.txt").write_text("\n".join(checksum_lines) + "\n", encoding="utf-8")

        with zipfile.ZipFile(archive_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as bundle:
            for file_path in sorted(path for path in bundle_root.rglob("*") if path.is_file()):
                bundle.write(file_path, file_path.relative_to(bundle_root).as_posix())

    checksum_path = archive_path.with_suffix(archive_path.suffix + ".sha256")
    checksum_path.write_text(f"{sha256_file(archive_path)}  {archive_path.name}\n", encoding="utf-8")
    return archive_path


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release-version", required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    bundle = create_bundle(args.release_version, args.output_dir.resolve())
    print(f"Created {bundle} ({bundle.stat().st_size} bytes)")
    print(f"Created {bundle}.sha256")


if __name__ == "__main__":
    main()