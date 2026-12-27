#!/usr/bin/env python3
"""16.0.0. Compile controller and builder calls on a host classpath or isolated AARs.

Run after verify-release.sh. Uses only local tools and files, without Android SDK
management, metadata overrides, or edits to the application's dependency graph.
"""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
BUILDER = """package host
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder

fun fromHost(url: String) = GSYVideoOptionBuilder().setUrl(url)
"""
SOURCE = """package host
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerController

fun startFromHost(controller: GSYPlayerController, url: String) {
    controller.setHeaders(mapOf("Accept" to "video/mp4"))
    controller.setUp(url = url, title = "sample", autoPlay = false)
    controller.play()
}
"""


def verify(args):
    compiler = [args.kotlinc]
    if args.compiler_classpath:
        compiler = ["java", "-cp", args.compiler_classpath, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"]
    with tempfile.TemporaryDirectory(prefix="gsy-host-") as tmp:
        folder = Path(tmp)
        source = folder / "Consumer.kt"
        if args.host_classpath:
            # Pass every artifact from the selected Android variant, including transitive metadata.
            classpath = Path(args.host_classpath).read_text(encoding="utf-8").split(os.pathsep)
        else:
            classpath = [str(args.stdlib.resolve())]
            for module in ("compose", "java", "base", "core", "ui-compose", "ui"):
                name = "gsyVideoPlayer-" + module
                aar = ROOT / name / "build/outputs/aar" / (name + "-release.aar")
                jar = folder / (name + ".jar")
                with ZipFile(aar) as archive:
                    jar.write_bytes(archive.read("classes.jar"))
                classpath.append(str(jar))
        source.write_text(BUILDER if args.builder else SOURCE, encoding="utf-8")
        subprocess.run(compiler + [
            "-version", "-no-stdlib", "-no-reflect", "-jvm-target", "1.8",
            "-classpath", os.pathsep.join(classpath), "-d", tmp, str(source),
        ], check=True)
        calls = subprocess.check_output(["javap", "-c", "-classpath", tmp, "host.ConsumerKt"], text=True)
        methods = ["GSYVideoOptionBuilder.setUrl"] if args.builder else [
            "GSYPlayerController." + name for name in ("setHeaders", "setUp", "play")
        ]
        for method in methods:
            if method not in calls:
                raise RuntimeError("Missing host call " + method)
        print("Host calls verified with", args.stdlib.name if args.stdlib else args.host_classpath.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    tools = parser.add_mutually_exclusive_group()
    tools.add_argument("--kotlinc", default="kotlinc", help="Local Kotlin compiler executable")
    tools.add_argument("--compiler-classpath", help="Local JVM classpath for Kotlin compiler-embeddable")
    inputs = parser.add_mutually_exclusive_group(required=True)
    inputs.add_argument("--stdlib", type=Path, help="Host kotlin-stdlib JAR for the standalone AAR checks")
    inputs.add_argument("--host-classpath", type=Path, help="File with AGP's resolved classpath and SDK boot JARs")
    parser.add_argument("--builder", action="store_true", help="Call the Java builder for an aggregate-only consumer")
    verify(parser.parse_args())
