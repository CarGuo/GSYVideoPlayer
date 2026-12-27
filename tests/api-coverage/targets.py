"""Create the descriptor allowlist. Resolving inherited bodies is distinct from executing them."""
import csv
import runpy
import sys
from pathlib import Path

def signatures(baseline, candidate):
    verifier = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'verify-api.py'))
    classes = verifier['load'](candidate.glob('com/shuyu/gsyvideoplayer*/17.0.0/*.aar'), True)
    with baseline.open(encoding='utf-8-sig') as stream:
        for row in csv.DictReader(stream):
            if row['kind'] != 'method':
                continue
            owner, name, desc = (row[k] for k in ('class', 'name', 'descriptor'))
            yield owner, name, desc
            todo, seen = [owner], set()
            while todo:
                current = todo.pop()
                if current in seen or current not in classes:
                    continue
                seen.add(current)
                _, parents, declared, _ = classes[current]
                if ('method', name, desc) in declared:
                    yield current, name, desc
                elif name != '<init>':
                    todo.extend(parents)

if __name__ == '__main__':
    for key in sorted(set(signatures(Path(sys.argv[1]), Path(sys.argv[2])))):
        print(*key, sep='\t')
