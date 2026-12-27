#!/usr/bin/env bash
# 17.0.0. This builds a JVM-only test agent in an external output directory.
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
dest=${1:?supply output directory}
baseline=${2:?supply the CSV produced by tests/verify-api.py}
candidate=${3:?supply the local Maven candidate directory}
mkdir -p "$dest/classes"
asm=${ASM_JAR:-$(python3 -B - <<'PY'
import os
from pathlib import Path
root = Path(os.getenv('GRADLE_USER_HOME', Path.home()/'.gradle'))/'caches/modules-2/files-2.1/org.ow2.asm/asm'
files = [p for p in root.glob('9.*/*/asm-*.jar') if p.name == 'asm-'+p.parents[1].name+'.jar']
if not files:
    raise SystemExit('Set ASM_JAR to a locally available ASM 9.x jar')
print(max(files, key=lambda p: tuple(map(int, p.parents[1].name.split('.')))))
PY
)}
python3 -B "$src/targets.py" "$baseline" "$candidate" > "$dest/targets.tsv"
cp "$asm" "$dest/asm.jar"
javac -proc:none --release 17 -cp "$dest/asm.jar" -d "$dest/classes" "$src/Recorder.java" "$src/Agent.java"
printf '%s\n' 'Premain-Class: gsy.test.coverage.Agent' 'Boot-Class-Path: recorder.jar' 'Class-Path: asm.jar' > "$dest/agent.mf"
(
  cd "$dest/classes"
  jar cf ../recorder.jar gsy/test/coverage/Recorder.class
  jar cfm ../api-probe.jar ../agent.mf gsy/test/coverage/Agent*.class
)
