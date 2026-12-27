#!/usr/bin/env python3
"""17.0.0. Compile 15/16 clients and a 16 playback engine, then execute their bytecode on 17.

The optional engine suite takes the core unit test runtime classpath (one line, path
separator delimited) and the local Robolectric API 33 SDK jar directory. It runs offline.
"""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile

CORE_PACKAGE = 'com.shuyu.gsyvideoplayer.core'
ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / 'gsyVideoPlayer-core/src/test/java' / CORE_PACKAGE.replace('.', '/')

def extract(repo, version, dest):
    jars = []
    for source in sorted(repo.glob(f'com/shuyu/gsyvideoplayer*/{version}/*.aar')):
        with zipfile.ZipFile(source) as aar:
            path = dest / (source.stem + '.jar')
            path.write_bytes(aar.read('classes.jar'))
            jars.append(str(path))
    return jars

def verify_engine(args, folder):
    # Only the published 16 base and Android are visible while compiling the implementor.
    # Do not recompile it when the 17 caller and the optional Robolectric suite are built.
    old = folder / 'gsyvideoplayer-base-16.0.0.jar'
    current = folder / 'gsyvideoplayer-core-17.0.0.jar'
    binary = folder / 'engine16'
    binary.mkdir()
    subprocess.run(['javac', '-proc:none', '-cp', os.pathsep.join(map(str, (args.android_jar, old))),
                    '-d', binary, FIXTURES / 'Engine16.java'], check=True)
    runtime = [str(binary), str(current), str(args.android_jar)]
    driver = ROOT / 'tests/engine-linkage/Engine16Linkage.java'
    subprocess.run(['javac', '-proc:none', '-cp', os.pathsep.join(runtime),
                    '-d', binary, driver], check=True)
    subprocess.run(['java', '-cp', os.pathsep.join(runtime),
                    CORE_PACKAGE + '.Engine16Linkage'], check=True)
    print('v16 PlaybackEngine and PreloadingEngine -> v17 core AAR linkage passed')

    if args.engine_test_classpath:
        # Exclude workspace builds so neither the fixture nor SDK can be shadowed by local classes.
        dependencies = [entry for entry in args.engine_test_classpath.read_text().strip().split(os.pathsep)
                        if entry and ROOT not in Path(entry).resolve().parents]
        classpath = os.pathsep.join(runtime + dependencies)
        subprocess.run(['javac', '-proc:none', '-cp', classpath, '-d', binary,
                        FIXTURES / 'Engine16CompatibilityTest.java'], check=True)
        subprocess.run(['java', '--add-opens', 'java.base/java.io=ALL-UNNAMED',
                        '-Drobolectric.offline=true', '-Drobolectric.dependency.dir=' + str(args.robolectric_dir),
                        '-cp', classpath, 'org.junit.runner.JUnitCore',
                        CORE_PACKAGE + '.Engine16CompatibilityTest'], check=True)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ('baseline', 'candidate', 'android-jar', 'ijk-aar'):
        parser.add_argument('--' + option, required=True, type=Path)
    parser.add_argument('--engine-test-classpath', type=Path, help='Core test runtime classpath file')
    parser.add_argument('--robolectric-dir', type=Path, help='Offline Robolectric API 33 directory')
    args = parser.parse_args()
    if bool(args.engine_test_classpath) != bool(args.robolectric_dir):
        parser.error('Pass --engine-test-classpath and --robolectric-dir together')
    with tempfile.TemporaryDirectory() as work:
        folder = Path(work)
        ijk = folder / 'ijk.jar'
        with zipfile.ZipFile(args.ijk_aar) as aar:
            ijk.write_bytes(aar.read('classes.jar'))
        boot = [str(args.android_jar), str(ijk)]
        new = extract(args.candidate, '17.0.0', folder)
        for major in (15,16):
            previous = extract(args.baseline, f'{major}.0.0', folder)
            statement = 'client.executePlayerCommand(action);' if major == 15 else (
                'if (client.executePlayerCommand(action)) throw new AssertionError("Missing owner accepted");')
            src = folder / f'Caller{major}.java'
            src.write_text(f'''
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
public final class Caller{major} extends GSYVideoBaseManager {{
    public static void main(String[] args) {{
        Caller{major} client = new Caller{major}();
        PlayerCommand action = p -> {{ throw new AssertionError("No active player"); }};
        {statement}
    }}
}}
''')
            subprocess.run(['javac','-proc:none','-cp',os.pathsep.join(boot+previous),str(src)],check=True)
            subprocess.run(['java','-cp',os.pathsep.join([work]+boot+new),src.stem],check=True)
            print(f'v{major} subclass -> v17 release AAR linkage passed')
        verify_engine(args, folder)

if __name__ == '__main__':
    main()
