#!/usr/bin/env python3
"""Compile 15/16 clients and a post-16 source engine, then execute their bytecode on 17.

The optional engine suite takes the core unit test runtime classpath (one line, path
separator delimited) and the local Robolectric API 33 SDK jar directory. It runs offline.
"""
import argparse
import os
import runpy
from pathlib import Path
import subprocess
import tempfile
import zipfile

TARGET = runpy.run_path(str(Path(__file__).with_name('verify-api.py')))['project_version']()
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
    # These contracts landed in 7e513aa5 after the 16.0.0 publication.
    # Compile the old implementation in isolation. Its three API classes must
    # never be present when the caller runs against the candidate.
    old = folder / 'post16'
    old.mkdir()
    contracts = ROOT / 'tests/engine-linkage/post16'
    subprocess.run(['javac', '-proc:none', '-cp', str(args.android_jar), '-d', old,
                    *sorted(contracts.glob('*.java'))], check=True)
    current = folder / f'gsyvideoplayer-core-{TARGET}.jar'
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
    print(f'post-16 PlaybackEngine and PreloadingEngine -> {TARGET} core AAR linkage passed')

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
        new = extract(args.candidate, TARGET, folder)
        for major in (15,16):
            previous = extract(args.baseline, f'{major}.0.0', folder)
            # v15 Central did not expose PlayerCommand. Intermediate builds
            # did, with a void descriptor. Test those too when passed as input.
            with zipfile.ZipFile(folder / f'gsyvideoplayer-java-{major}.0.0.jar') as jar:
                has_command = 'com/shuyu/gsyvideoplayer/GSYVideoBaseManager$PlayerCommand.class' in jar.namelist()
            statement = ''
            if major == 16 or has_command:
                statement = 'PlayerCommand action = p -> { throw new AssertionError("No active player"); };'
                statement += ('client.executePlayerCommand(action);' if major == 15 else
                    'if (client.executePlayerCommand(action)) throw new AssertionError("Missing owner accepted");')
            src = folder / f'Caller{major}.java'
            src.write_text(f'''
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
public final class Caller{major} extends GSYVideoBaseManager {{
    public static void main(String[] args) {{
        Caller{major} client = new Caller{major}();
        client.setPlayTag("playlist");
        client.setPlayPosition(17);
        if (!"playlist".equals(client.getPlayTag()) || client.getPlayPosition() != 17
                || client.playPosition != 17 || client.getPlayer() != null) throw new AssertionError("manager state");
        {statement}
    }}
}}
''')
            subprocess.run(['javac','-proc:none','-cp',os.pathsep.join(boot+previous),str(src)],check=True)
            subprocess.run(['java','-cp',os.pathsep.join([work]+boot+new),src.stem],check=True)
            print(f'v{major} subclass -> {TARGET} release AAR linkage passed')
        verify_engine(args, folder)

if __name__ == '__main__':
    main()
