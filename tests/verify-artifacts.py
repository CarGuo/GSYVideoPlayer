"""Verify the actual AAR, APK, AAB, R8 mapping, Kotlin metadata and publication metadata."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZIP_STORED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
ABIS = {"arm64-v8a": "armv64", "armeabi-v7a": "armv7a", "x86_64": "x86_64"}
ALI_DNS = b"Lcom/aliyun/dns/DomainProcessor;"
ALI_REGISTRATIONS = {b"nAddEnhancedHttpDnsDomain", b"nAddPreResolveDomain"}


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def aar(module):
    name = f"gsyVideoPlayer-{module}"
    return ZipFile(ROOT / name / "build/outputs/aar" / f"{name}-release.aar")


def verify_ali_rules():
    # 17.0.0. Both artifacts are used independently. A keepnames rule permits
    # shrinking the two unused static native methods registered by AliyunPlayer.
    for module in ("ali", "aliplay"):
        with aar(module) as package:
            rules = re.sub(r"#.*", "", package.read("proguard.txt").decode())
        for annotation in ("API", "CalledByNative"):
            require(re.search(rf"(?m)^-dontwarn[ \t]+com\.aliyun\.aio\.keep\.{annotation}[ \t]*$", rules),
                    f"{module} AAR missing AIO annotation rule for {annotation}")
        for namespace in ("com.aliyun", "com.cicada.player"):
            rule = (r"(?m)^-keepclasseswithmembers,includedescriptorclasses\s+class\s+"
                    + re.escape(namespace) + r"\.\*\*\s*\{\s*native\s+<methods>\s*;\s*\}")
            require(re.search(rule, rules), f"{module} AAR missing native registration rule for {namespace}")


def verify_consumer_rules():
    verify_ali_rules()
    for module, tokens in {
        "ijk": ("postEventFromNative", "IAndroidIO", "IMediaDataSource", "IjkMediaException", "FFmpegApi"),
        "java": ("GSYBaseVideoPlayer", "java.lang.Boolean", "IPlayerManager", "ICacheManager"),
        "cast": ("UpnpService", "UpnpAction", "AbstractDatatype"),
        "rtmp": ("io.antmedia.rtmp_client",),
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
    with aar("rtmp") as package:
        native = {entry for entry in package.namelist() if entry.endswith(".so")}
        require(native == {f"jni/{abi}/librtmp-jni.so" for abi in ABIS}, f"RTMP ABI set {native}")
        for entry in native:
            verify_elf(package.read(entry), entry)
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


class Dex:
    """Read class_defs and encoded methods. A type or method ID alone can be an unresolved reference."""
    def __init__(self, data):
        require(data[:4] == b"dex\n", "Unexpected DEX header")
        self.data = data
        self.strings, self.types, self.protos, self.methods = struct.unpack_from("<I4xI4xI12xI", data, 60)

    def uint(self, pos):
        return struct.unpack_from("<I", self.data, pos)[0]

    def uleb(self, pos):
        value = 0
        for shift in range(0, 35, 7):
            byte = self.data[pos]
            pos += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, pos
        raise RuntimeError("Malformed DEX ULEB128")

    def string(self, index):
        _, start = self.uleb(self.uint(self.strings + 4 * index))
        return self.data[start:self.data.index(b"\0", start)]

    def descriptor(self, index):
        return self.string(self.uint(self.types + 4 * index))

    def definitions(self):
        count, offset = struct.unpack_from("<II", self.data, 96)
        for pos in range(offset, offset + count * 32, 32):
            index = self.uint(pos)
            yield self.descriptor(index), index, self.uint(pos + 24)

    def native_methods(self, owner, pos):
        if not pos:
            return
        static, pos = self.uleb(pos)
        instance, pos = self.uleb(pos)
        direct, pos = self.uleb(pos)
        virtual, pos = self.uleb(pos)
        for _ in range(2 * (static + instance)):  # field_idx_diff and access_flags
            _, pos = self.uleb(pos)
        # method_idx_diff restarts at zero for virtual (instance) methods.
        for is_direct, count in ((True, direct), (False, virtual)):
            index = 0
            for _ in range(count):
                delta, pos = self.uleb(pos)
                index += delta
                flags, pos = self.uleb(pos)
                code, pos = self.uleb(pos)
                if not flags & 0x100:  # ACC_NATIVE
                    continue
                cls, proto, name = struct.unpack_from("<HHI", self.data, self.methods + 8 * index)
                require(cls == owner and not code and (is_direct or not flags & 8),
                        "Invalid DEX native method definition")
                result, params = struct.unpack_from("<II", self.data, self.protos + 12 * proto + 4)
                ids = struct.unpack_from(f"<{self.uint(params)}H", self.data, params + 4) if params else ()
                signature = b"(" + b"".join(map(self.descriptor, ids)) + b")" + self.descriptor(result)
                yield self.string(name), signature, bool(flags & 8)  # ACC_STATIC


def dex_files(package, prefix=""):
    for name in package.namelist():
        if re.fullmatch(re.escape(prefix) + r"classes[0-9]*\.dex", name):
            yield Dex(package.read(name))


def dex_classes(apk):
    with ZipFile(apk) as package:
        return {name for dex in dex_files(package) for name, _, _ in dex.definitions()}


def class_native_methods(data):
    """Read method_info from a JVM class without resolving its Android dependencies."""
    stream = io.BytesIO(data)

    def u2():
        return struct.unpack(">H", stream.read(2))[0]

    require(stream.read(4) == b"\xca\xfe\xba\xbe", "Bad Ali class header")
    stream.seek(8)  # skip minor and major version
    pool = {}
    # JVMS 4.4: only Utf8 and Class constants are needed for JNI descriptors.
    widths = {3: 4, 4: 4, 5: 8, 6: 8, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4,
              15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    index, count = 1, u2()
    while index < count:
        tag = stream.read(1)[0]
        if tag == 1:
            pool[index] = stream.read(u2())
        elif tag == 7:
            pool[index] = u2()
        else:
            stream.seek(widths[tag], 1)
        index += 2 if tag in (5, 6) else 1
    stream.seek(2, 1)  # access_flags
    owner = b"L" + pool[pool[u2()]] + b";"
    stream.seek(2, 1)  # super_class
    stream.seek(2 * u2(), 1)  # interfaces
    for methods in (False, True):  # fields, then methods
        for _ in range(u2()):
            flags, name, descriptor = u2(), u2(), u2()
            if methods and flags & 0x100:
                yield owner, pool[name], pool[descriptor], bool(flags & 8)
            for _ in range(u2()):
                _, size = struct.unpack(">HI", stream.read(6))
                stream.seek(size, 1)


def ali_sdk_methods(aar_path):
    with ZipFile(aar_path) as sdk, ZipFile(io.BytesIO(sdk.read("classes.jar"))) as jar:
        methods = {method for entry in jar.namelist() if entry.endswith(".class")
                   for method in class_native_methods(jar.read(entry))}
    require(methods, f"No native methods in {aar_path}")
    return methods


def verify_ali_jni(package, prefix="", expected=None):
    # 17.0.0. The pre-fix APK retained DomainProcessor.<clinit> while dropping
    # both JNI targets. RegisterNatives aborted the process before playback.
    actual = set()
    definitions = 0
    for dex in dex_files(package, "base/dex/" if prefix else ""):
        for descriptor, owner, data in dex.definitions():
            if not descriptor.startswith((b"Lcom/aliyun/", b"Lcom/cicada/player/")):
                continue
            if descriptor == ALI_DNS:
                definitions += 1
            for method in dex.native_methods(owner, data):
                actual.add((descriptor, *method))
    require(definitions == 1, f"{package.filename}: expected one DomainProcessor definition, found {definitions}")
    missing = {name for name in ALI_REGISTRATIONS if (ALI_DNS, name, b"(Ljava/lang/String;)V", True) not in actual}
    require(not missing, f"{package.filename}: missing static native DomainProcessor methods "
            f"{sorted(name.decode() for name in missing)} (Ljava/lang/String;)V")
    if expected is not None:
        require(actual == expected, f"{package.filename}: Ali JNI definitions differ from reference, "
                f"missing {sorted(expected - actual)[:3]}, unexpected {sorted(actual - expected)[:3]}")
    for abi in ("arm64-v8a", "armeabi-v7a"):
        for library in ("saasCorePlayer", "alivcffmpeg", "saasDownloader"):
            path = f"{prefix}lib/{abi}/lib{library}.so"
            require(path in package.namelist(), f"{package.filename} missing {path}")
    return actual


def verify_standalone(backend, expected=None):
    # 17.0.0. Inspect each package before the next invocation replaces it.
    out = ROOT / "tests/session-consumer/build/outputs"
    with (out / "mapping/release/mapping.txt").open() as stream:
        require(stream.readline().strip() == "# compiler: R8", "Standalone consumer must use R8")
    apk, = (out / "apk/release").glob("*.apk")
    with ZipFile(apk) as package:
        if backend == "ali":
            verify_ali_jni(package, expected=expected)
        libs = {path for path in package.namelist() if path.startswith("lib/") and path.endswith(".so")}
        rtmp = {path for path in libs if path.endswith("/librtmp-jni.so")}
        require(rtmp == ({f"lib/{abi}/librtmp-jni.so" for abi in ABIS} if backend == "media3" else set()),
                f"{backend}: unexpected RTMP ABIs {rtmp}")
        require(any("libsaasCorePlayer" in path for path in libs) == (backend == "ali"), "Ali runtime leak")
        verify_package_libraries(package, "", verify_native_libraries() if backend == "ijk" else {})
    print(backend, "standalone R8 and JNI passed")


def verify_instrumentation(out, app):
    # 16.0.0: AGP deduplicates dependencies before R8. The runner once crashed
    # before its first test because both APKs lacked the actual Trace definition.
    directory = out / "apk/androidTest/release"
    test = directory / json.loads((directory / "output-metadata.json").read_text())["elements"][0]["outputFile"]
    runner = b"Landroidx/test/runner/AndroidJUnitRunner;"
    case = b"Lcom/shuyu/gsy/fulltest/PlaybackDeviceTest;"
    app_classes, test_classes = dex_classes(app), dex_classes(test)
    tests = {runner, case, b"Lcom/shuyu/gsy/fulltest/SessionDeviceTest;"}
    require(tests <= test_classes and not tests & app_classes,
            "Instrumentation must be confined to the test APK")
    require(b"Landroidx/tracing/Trace;" in test_classes | app_classes, "Runner missing Trace")
    duplicates = {name for name in app_classes & test_classes if name.startswith(b"Landroidx/tracing/")}
    require(not duplicates, "Ambiguous runner tracing classes")


def verify_apk(module, api, hashes, build_dir="build", ali_expected=None):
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
        for token in ("com.shuyu.gsy.fulltest.LabActivity", "com.shuyu.gsy.fulltest.SessionLabActivity", "postEventFromNative("):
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
            if module == "app" or any(path.endswith("/libsaasCorePlayer.so") for path in names):
                verify_ali_jni(package, prefix, ali_expected)
            for abi in ABIS:
                path = f"{prefix}lib/{abi}/librtmp-jni.so"
                require(path in names, f"{artifact.name} missing {path}")
            if artifact == bundle:
                path = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"
                require(package.read(path) == (mapping / "mapping.txt").read_bytes(),
                        f"{module} AAB contains a different R8 mapping")
    if build_dir == "build/compose-smoke":
        require("com.shuyu.gsy.fulltest.ComposeSmokeActivity" in (mapping / "mapping.txt").read_text(),
                "Missing Compose activity in minified consumer")
    print(module, build_dir, header[1], header[2], "APK", apk.stat().st_size, "AAB", bundle.stat().st_size, "bytes")


def ali_sdk_version():
    versions = re.findall(r'''(?m)^[ \t]*["']com\.aliyun\.sdk\.android:AliyunPlayer:'''
                          r'''(\d+\.\d+\.\d+-full)["'][ \t]*,?[ \t]*$''',
                          (ROOT / "gradle/dependencies.gradle").read_text())
    require(len(versions) == 1, "Expected one pinned AliyunPlayer full dependency")
    return versions[0]


def verify_ali_metadata(name, channel, metadata, pom_root, ns, sdk_version, project_version):
    # 17.0.0. Only the compatibility module exposes AliyunPlayer on the API classpath.
    label = f"{name}/{channel}"
    exported = name == "gsyVideoPlayer-aliplay"
    require(metadata["component"]["version"] == pom_root.findtext("m:version", "", ns) == project_version,
            f"{label} expected project version {project_version} in POM and module.json")
    group = "com.aliyun.sdk.android"
    pom = [(d.findtext("m:groupId", "", ns), d.findtext("m:version", "", ns), d.findtext("m:scope", "", ns))
           for d in pom_root.findall("m:dependencies/m:dependency", ns)
           if d.findtext("m:artifactId", "", ns) == "AliyunPlayer"]
    require(pom == [(group, sdk_version, "compile" if exported else "runtime")],
            f"{label} expected AliyunPlayer {sdk_version} with correct POM scope, found {pom}")
    for usage in ("java-api", "java-runtime"):
        variants = [v for v in metadata["variants"] if v["attributes"].get("org.gradle.category") == "library"
                    and v["attributes"].get("org.gradle.usage") == usage]
        require(len(variants) == 1, f"{label} expected one {usage} library variant")
        deps = [(d["group"], d.get("version")) for d in variants[0].get("dependencies", [])
                if d["module"] == "AliyunPlayer"]
        expected = [(group, {"requires": sdk_version})] if exported or usage == "java-runtime" else []
        require(deps == expected, f"{label} {usage} expected AliyunPlayer {expected}, found {deps}")


def verify_metadata():
    published_modules = sorted(
        p.name for p in ROOT.iterdir()
        if p.is_dir() and (p.name == "gsyVideoPlayer" or p.name.startswith("gsyVideoPlayer-"))
        and (p / "build/publications/release/module.json").is_file()
    )
    expected = {"gsyVideoPlayer"} | {"gsyVideoPlayer-" + name for name in (
        "java", "armv7a", "armv64", "x86_64", "ex_so", "proxy_cache",
        "cast", "rtmp", "exo_player2", "base", "aliplay", "compose",
        "core", "media3", "ijk", "system", "ali", "ui", "ui-compose")}
    require(set(published_modules) == expected, f"Wrong publication set: {expected ^ set(published_modules)}")
    sdk_version = ali_sdk_version()
    project_version, = re.findall(r"(?m)^PROJ_VERSION=(\S+)$", (ROOT / "gradle.properties").read_text())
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
            # A Gradle graph can inherit a platform that a standalone Maven POM cannot see.
            managed = set()
            for bom in pom_root.findall("m:dependencyManagement/m:dependencies/m:dependency", ns):
                if (bom.findtext("m:groupId", "", ns), bom.findtext("m:artifactId", "", ns),
                    bom.findtext("m:scope", "", ns), bom.findtext("m:type", "", ns)) != (
                        "androidx.compose", "compose-bom", "import", "pom"):
                    continue
                version = bom.findtext("m:version", "", ns)
                cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
                directory = cache / "caches/modules-2/files-2.1/androidx.compose/compose-bom" / version
                files = list(directory.glob(f"*/compose-bom-{version}.pom"))
                require(version and files, f"Missing imported Compose BOM {version}")
                managed.update((d.findtext("m:groupId", "", ns), d.findtext("m:artifactId", "", ns))
                               for d in ET.parse(files[0]).findall("m:dependencyManagement/m:dependencies/m:dependency", ns)
                               if d.findtext("m:version", "", ns))
            for dep in pom_deps:
                key = dep.findtext("m:groupId", "", ns), dep.findtext("m:artifactId", "", ns)
                require(dep.findtext("m:version", "", ns).strip() or key in managed,
                        f"{name}/{channel}: no version or imported constraint for {key}")
            metadata = json.loads(metadata_file.read_text())
            if name in ("gsyVideoPlayer-ali", "gsyVideoPlayer-aliplay"):
                verify_ali_metadata(name, channel, metadata, pom_root, ns, sdk_version, project_version)
            deps = [dep for variant in metadata["variants"] for dep in variant.get("dependencies", [])]
            if name in ("gsyVideoPlayer-java", "gsyVideoPlayer-compose"):
                forbidden = {"gsyvideoplayer-media3", "gsyvideoplayer-rtmp", "gsyvideoplayer-exo2"}
                require(not forbidden.intersection(d["module"] for d in deps)
                        and not forbidden.intersection(d.findtext("m:artifactId", "", ns) for d in pom_deps),
                        f"{name}/{channel}: unexpected Media3 dependency")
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
            if name in ("gsyVideoPlayer-compose", "gsyVideoPlayer-ui-compose"):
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
            # 17.0.0. No default or driver graph may pull in Cast Framework transitively.
            require(not any(d["module"] == "media3-cast" for d in deps), f"{name} leaks media3-cast")
            require(not any(d.findtext("m:artifactId", "", ns) == "media3-cast" for d in pom_deps),
                    f"{name} leaks media3-cast via POM")
            if name in ("gsyVideoPlayer-exo_player2", "gsyVideoPlayer-aliplay"):
                delegate = "gsyvideoplayer-media3" if name.endswith("player2") else "gsyvideoplayer-ali"
                require(any(dep["module"] == delegate for dep in deps), f"{name} must delegate to {delegate}")
            if name in {"gsyVideoPlayer-" + layer for layer in
                        ("core", "ui", "ui-compose", "media3", "system", "ijk", "ali", "cast", "proxy_cache")}:
                blocked = {"gsyvideoplayer-java", "gsyvideoplayer-compose", "gsyvideoplayer-base",
                           "gsyvideoplayer-exo2", "gsyvideoplayer-aliplay"}
                require(not {d["module"] for d in deps} & blocked, f"{name} depends on high-level APIs")
                require(not {d.findtext("m:artifactId", "", ns) for d in pom_deps} & blocked,
                        f"{name} POM depends on high-level APIs")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ali-jni", type=Path, nargs="+", help="Check Ali AAR rules and JNI definitions in APK/AAB files")
    parser.add_argument("--ali-sdk-aar", type=Path, help="Compare all JNI signatures with the supplied vendor AAR")
    parser.add_argument("--standalone", choices=("media3", "system", "ijk", "ali"))
    args = parser.parse_args()
    ali_expected = ali_sdk_methods(args.ali_sdk_aar) if args.ali_sdk_aar else None
    if args.ali_jni:
        verify_ali_rules()
        for path in args.ali_jni:
            with ZipFile(path) as package:
                verify_ali_jni(package, "base/" if path.suffix == ".aab" else "", ali_expected)
            print(path.name, len(ali_expected) if ali_expected else "DNS", "Ali JNI registrations passed")
        raise SystemExit(0)
    verify_consumer_rules()
    # verify-release.sh already builds an unshrunk D8 consumer of the same pinned SDK.
    # Compare its declarations with every R8 deliverable, without relying on a Gradle cache path.
    debug, = (ROOT / "app/build/outputs/apk/debug").glob("*.apk")
    with ZipFile(debug) as package:
        ali_expected = verify_ali_jni(package, expected=ali_expected)
    print("Ali JNI reference", len(ali_expected), "native methods")
    if args.standalone:
        verify_standalone(args.standalone, ali_expected)
        raise SystemExit(0)
    verify_standalone("ali", ali_expected)
    hashes = verify_native_libraries()
    verify_compose_kotlin_metadata()
    verify_apk("tests/r8-consumer", 23, hashes, ali_expected=ali_expected)
    verify_apk("tests/r8-consumer", 23, hashes, "build/compose-smoke", ali_expected)
    verify_apk("tests/r8-consumer", 24, hashes, "build/playback-lab", ali_expected)
    verify_apk("app", 26, hashes, ali_expected=ali_expected)
    verify_metadata()
    print("AAR rules, IJK identity, R8, ABI coverage and metadata passed")
