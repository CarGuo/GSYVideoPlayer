"""Post-15.0.0 / 16.0.0. Verify the actual AAR, APK, AAB, R8 mapping, Kotlin metadata and publication metadata."""
import hashlib
import io
import json
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZIP_STORED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
ABIS = {"arm64-v8a": "armv64", "armeabi-v7a": "armv7a", "x86_64": "x86_64"}


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def aar(module):
    name = f"gsyVideoPlayer-{module}"
    return ZipFile(ROOT / name / "build/outputs/aar" / f"{name}-release.aar")


def verify_consumer_rules():
    for module, tokens in {
        "base": ("postEventFromNative", "IAndroidIO", "IMediaDataSource", "IjkMediaException", "FFmpegApi"),
        "java": ("GSYBaseVideoPlayer", "java.lang.Boolean", "IPlayerManager", "ICacheManager"),
        "cast": ("UpnpService", "UpnpAction", "AbstractDatatype"),
        "rtmp": ("io.antmedia.rtmp_client",),
        "aliplay": ("com.aliyun.aio.keep",),
    }.items():
        with aar(module) as package:
            rules = package.read("proguard.txt").decode()
            for token in tokens:
                require(token in rules, f"{module} AAR missing {token}")


def verify_elf(data, member):
    require(data[:4] == b"\x7fELF", f"Invalid ELF {member}")
    if Path(member).parent.name in ("arm64-v8a", "x86_64"):
        require(data[4] == 2, f"Expected 64-bit ELF {member}")
    if data[4] != 2:
        return
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    segments = [i for i in range(offset, offset + size * count, size)
                if struct.unpack_from("<I", data, i)[0] == 1]
    require(segments, f"No ELF LOAD segment {member}")
    for i in segments:
        file_offset, address, alignment = struct.unpack_from("<QQ24xQ", data, i + 8)
        require(alignment >= 16384 and not (alignment & (alignment - 1))
                and (address - file_offset) % alignment == 0, f"ELF alignment {member}")


def verify_native_libraries():
    manifest = (ROOT / "doc/IJK_FFMPEG6_NATIVE.md").read_text()
    rows = re.findall(r"\| `([^\s]+?)` \| `(lib\w+\.so)` \| `([a-f0-9]{64})`", manifest)
    hashes = {(abi, name): digest for abi, name, digest in rows}
    expected = {(abi, f"lib{lib}.so") for abi in ABIS for lib in ("ijkplayer", "ijkffmpeg", "ijksdl")}
    require(len(rows) == len(expected) and hashes.keys() == expected, "Expected three IJK libraries per current ABI")
    with aar("ex_so") as package:
        for (abi, name), digest in hashes.items():
            member = f"jni/{abi}/{name}"
            data = package.read(member)
            require(hashlib.sha256(data).hexdigest() == digest, f"Unexpected native library {member}")
            if name == "libijkffmpeg.so":
                require(b"FFmpeg version n6.1.7\0" in data and b"OpenSSL 3.5.10 " in data,
                        f"Unexpected FFmpeg or OpenSSL version in {member}")
            with aar(ABIS[abi]) as split:
                require(data == split.read(member), f"Split mismatch {member}")
            verify_elf(data, member)
    return hashes


def verify_package_libraries(package, prefix, hashes):
    # 16.0.0: A matching AAR does not prove the APK or AAB selected the same IJK build.
    expected = {f"{prefix}lib/{abi}/{name}": digest for (abi, name), digest in hashes.items()}
    native_path = r"[^/]+/lib/[^/]+/[^/]+\.so" if prefix else r"lib/[^/]+/[^/]+\.so"
    for entry in package.infolist():
        name = entry.filename
        if not re.fullmatch(native_path, name):
            continue
        data = package.read(entry)
        verify_elf(data, name)
        if name.rsplit("/", 1)[-1].startswith("libijk"):
            require(hashlib.sha256(data).hexdigest() == expected.pop(name, None),
                    f"{package.filename} unexpected IJK library {name}")
        if not prefix and entry.compress_type == ZIP_STORED:
            # APK direct loading uses the local ZIP header, whose padding may differ
            # from the central directory. AAB entries are repacked on delivery.
            package.fp.seek(entry.header_offset + 26)
            filename_size, extra_size = struct.unpack("<HH", package.fp.read(4))
            start = entry.header_offset + 30 + filename_size + extra_size
            require(start % 16384 == 0, f"{package.filename} unaligned native library {name}")
    require(not expected, f"{package.filename} missing IJK libraries {sorted(expected)}")


def verify_compose_kotlin_metadata():
    with aar("compose") as package:
        jar_data = package.read("classes.jar")
    with ZipFile(io.BytesIO(jar_data)) as jar:
        cls = jar.read("com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.class")
    with tempfile.NamedTemporaryFile(suffix=".class") as tmp:
        tmp.write(cls)
        tmp.flush()
        out = subprocess.check_output(["javap", "-v", tmp.name], text=True)
    require("mv=[2,0,0]" in out, f"Expected Kotlin metadata mv=[2,0,0] in GSYPlayerController.class")


def dex_classes(apk):
    """Read definitions, not referenced strings. An unresolved class still has a type ID."""
    classes = set()
    with ZipFile(apk) as package:
        for name in package.namelist():
            if not re.fullmatch(r"classes[0-9]*\.dex", name):
                continue
            dex = package.read(name)
            require(dex[:4] == b"dex\n", f"Unexpected DEX header in {apk.name}")
            strings, _, types = struct.unpack_from("<III", dex, 60)
            count, offset = struct.unpack_from("<II", dex, 96)
            for pos in range(offset, offset + count * 32, 32):
                index, = struct.unpack_from("<I", dex, pos)
                descriptor, = struct.unpack_from("<I", dex, types + 4 * index)
                start, = struct.unpack_from("<I", dex, strings + 4 * descriptor)
                # Skip the ULEB128 string length.
                while dex[start] & 0x80:
                    start += 1
                start += 1
                classes.add(dex[start:dex.index(b"\0", start)])
    return classes


def verify_instrumentation(out, app):
    # 16.0.0: AGP deduplicates dependencies before R8. The runner once crashed
    # before its first test because both APKs lacked the actual Trace definition.
    test, = (out / "apk/androidTest/release").glob("*.apk")
    runner = b"Landroidx/test/runner/AndroidJUnitRunner;"
    case = b"Lcom/shuyu/gsy/fulltest/PlaybackDeviceTest;"
    app_classes, test_classes = dex_classes(app), dex_classes(test)
    require({runner, case} <= test_classes and not {runner, case} & app_classes,
            "Instrumentation must be confined to the test APK")
    require(b"Landroidx/tracing/Trace;" in test_classes | app_classes, "Runner missing Trace")
    duplicates = {name for name in app_classes & test_classes if name.startswith(b"Landroidx/tracing/")}
    require(not duplicates, "Ambiguous runner tracing classes")


def verify_apk(module, api, hashes, build_dir="build"):
    out = ROOT / module / build_dir / "outputs"
    mapping = out / "mapping/release"
    with (mapping / "mapping.txt").open() as stream:
        header = [stream.readline().strip() for _ in range(5)]
    require("# compiler: R8" in header and f"# min_api: {api}" in header, str(header))
    rules = (mapping / "configuration.txt").read_text()
    require(not re.search(r"^-(dontoptimize|dontobfuscate|dontshrink|ignorewarnings)\b", rules, re.M),
            f"Global R8 opt-out in {module}")
    if api == 23:
        seeds = (mapping / "seeds.txt").read_text()
        for token in ("SmokeActivity$Host(android.content.Context,java.lang.Boolean)",
                      "SmokeActivity$Host(android.content.Context)", "SmokeActivity$Engine()",
                      "SmokeActivity$Cache()", "postEventFromNative("):
            require(token in seeds, f"Missing reflective entry {token}")
    if build_dir == "build/playback-lab":
        seeds = (mapping / "seeds.txt").read_text()
        for token in ("LabActivity$Host(android.content.Context,java.lang.Boolean)",
                      "LabActivity$Host(android.content.Context)", "postEventFromNative("):
            require(token in seeds, f"Missing reflective entry {token}")
    folder = out / "apk/release"
    apk = folder / json.loads((folder / "output-metadata.json").read_text())["elements"][0]["outputFile"]
    if build_dir == "build/playback-lab":
        verify_instrumentation(out, apk)
    bundle, = (out / "bundle/release").glob("*.aab")
    for artifact, prefix in ((apk, ""), (bundle, "base/")):
        with ZipFile(artifact) as package:
            names = set(package.namelist())
            verify_package_libraries(package, prefix, hashes)
            for abi in ABIS:
                libraries = ["rtmp-jni"]
                # The optional Ali SDK in the demo only ships its playback libraries for ARM.
                if module == "app" and abi in ("arm64-v8a", "armeabi-v7a"):
                    libraries.extend(["saasCorePlayer", "alivcffmpeg"])
                for lib in libraries:
                    path = f"{prefix}lib/{abi}/lib{lib}.so"
                    require(path in names, f"{artifact.name} missing {path}")
            if artifact == bundle:
                path = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"
                require(package.read(path) == (mapping / "mapping.txt").read_bytes(),
                        f"{module} AAB contains a different R8 mapping")
    if build_dir == "build/compose-smoke":
        require("com.shuyu.gsy.fulltest.ComposeSmokeActivity" in (mapping / "mapping.txt").read_text(),
                "Missing Compose activity in minified consumer")
    print(module, build_dir, header[1], header[2], "APK", apk.stat().st_size, "AAB", bundle.stat().st_size, "bytes")


def verify_metadata():
    published_modules = sorted(
        p.name for p in ROOT.iterdir()
        if p.is_dir() and (p.name == "gsyVideoPlayer" or p.name.startswith("gsyVideoPlayer-"))
        and (p / "build/publications/release/module.json").is_file()
    )
    require(len(published_modules) == 15, f"Expected 15 published modules, found {len(published_modules)}: {published_modules}")
    for channel in ("release", "mavenCentral"):
        for name in published_modules:
            folder = ROOT / name / "build/publications" / channel
            metadata_file = folder / "module.json"
            pom_file = folder / "pom-default.xml"
            require(metadata_file.is_file() and pom_file.is_file(), f"Missing metadata or POM for {name}/{channel}")
            pom_text = pom_file.read_text()
            pom_root = ET.fromstring(pom_text)
            ns = {"m": "http://maven.apache.org/POM/4.0.0"}
            pom_deps = pom_root.findall("m:dependencies/m:dependency", ns)
            metadata = json.loads(metadata_file.read_text())
            deps = [dep for variant in metadata["variants"] for dep in variant.get("dependencies", [])]
            groups = {dep["group"] for dep in deps}
            for group in ("org.jupnp", "org.eclipse.jetty"):
                require((group in groups) == (name == "gsyVideoPlayer-cast"), f"{name}/{channel} module.json {group}")
                has_group_pom = any(
                    (dep.findtext("m:groupId", "", ns) == group) for dep in pom_deps
                )
                require(has_group_pom == (name == "gsyVideoPlayer-cast"),
                        f"{name}/{channel} pom {group}")
            kotlin_deps = [dep for dep in deps if dep["group"] == "org.jetbrains.kotlin" and dep["module"].startswith("kotlin-stdlib")]
            pom_kotlin_deps = [
                dep for dep in pom_deps
                if dep.findtext("m:groupId", "", ns) == "org.jetbrains.kotlin"
                and dep.findtext("m:artifactId", "", ns).startswith("kotlin-stdlib")
            ]
            if name == "gsyVideoPlayer-compose":
                require(bool(kotlin_deps), f"{name}/{channel} missing kotlin-stdlib in module.json")
                require(bool(pom_kotlin_deps), f"{name}/{channel} missing kotlin-stdlib in pom")
                for dep in kotlin_deps:
                    require(dep["module"] == "kotlin-stdlib" and dep.get("version", {}).get("requires") == "2.0.21",
                            f"{name}/{channel} unexpected kotlin-stdlib version: {dep}")
                require(
                    len(pom_kotlin_deps) == 1
                    and pom_kotlin_deps[0].findtext("m:artifactId", "", ns) == "kotlin-stdlib"
                    and pom_kotlin_deps[0].findtext("m:version", "", ns) == "2.0.21",
                    f"{name}/{channel} unexpected kotlin-stdlib version in pom",
                )
            else:
                require(not kotlin_deps, f"{name}/{channel} unexpectedly leaks kotlin-stdlib in module.json: {kotlin_deps}")
                require(not pom_kotlin_deps, f"{name}/{channel} unexpectedly leaks kotlin-stdlib in pom")
            if name == "gsyVideoPlayer-exo_player2":
                # 16.0.0: Cast Framework carries incompatible Kotlin 2.1 module metadata of
                # its own. Older AGP also aligns the compile stdlib with the runtime one.
                variants = {}
                for variant in metadata["variants"]:
                    attributes = variant["attributes"]
                    if attributes.get("org.gradle.category") != "library":
                        continue
                    usage = attributes["org.gradle.usage"]
                    if usage in ("java-api", "java-runtime"):
                        require(usage not in variants, f"{name}/{channel} duplicate variant {usage}")
                        variants[usage] = [
                            d for d in variant.get("dependencies", [])
                            if d["group"] == "androidx.media3" and d["module"] == "media3-cast"
                        ]
                require(variants.get("java-api") == [] and len(variants.get("java-runtime", [])) == 1,
                        f"{name}/{channel} media3-cast must be runtime-only")
                expected_excludes = {("org.jetbrains.kotlin", "kotlin-stdlib")}
                excludes = {(d["group"], d["module"]) for d in variants["java-runtime"][0].get("excludes", [])}
                require(excludes == expected_excludes, f"{name}/{channel} unexpected Cast exclusions: {excludes}")
                pom_cast_deps = [
                    dep for dep in pom_deps
                    if dep.findtext("m:groupId", "", ns) == "androidx.media3"
                    and dep.findtext("m:artifactId", "", ns) == "media3-cast"
                ]
                require(len(pom_cast_deps) == 1
                        and pom_cast_deps[0].findtext("m:scope", "", ns) == "runtime",
                        f"{name}/{channel} pom must preserve media3-cast at runtime only")
                pom_excludes = {
                    (ex.findtext("m:groupId", "", ns), ex.findtext("m:artifactId", "", ns))
                    for ex in pom_cast_deps[0].findall("m:exclusions/m:exclusion", ns)
                }
                require(pom_excludes == expected_excludes, f"{name}/{channel} pom Cast exclusions: {pom_excludes}")


if __name__ == "__main__":
    verify_consumer_rules()
    hashes = verify_native_libraries()
    verify_compose_kotlin_metadata()
    verify_apk("tests/r8-consumer", 23, hashes)
    verify_apk("tests/r8-consumer", 23, hashes, "build/compose-smoke")
    verify_apk("tests/r8-consumer", 24, hashes, "build/playback-lab")
    verify_apk("app", 26, hashes)
    verify_metadata()
    print("AAR rules, IJK identity, R8, ABI coverage and metadata passed")
