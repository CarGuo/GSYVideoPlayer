#!/usr/bin/env python3
"""17.0.0. Join descriptor observations without treating a signature lookup as execution."""

import argparse
import collections
import csv
from pathlib import Path


def records(inputs):
    result = collections.defaultdict(set)
    for source in inputs:
        files = sorted(source.glob('*.tsv')) if source.is_dir() else [source]
        if not files:
            raise ValueError(f'No observations in {source}')
        for file in files:
            for line in file.read_text().splitlines():
                if not line.strip():
                    continue
                columns = line.split('\t')
                if len(columns) != 4 or columns[0] not in {'E','I','P','S','V','R'}:
                    raise ValueError(f'Invalid record or transformation failure in {file}')
                result[tuple(columns[1:])].add(columns[0])
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--api', required=True, type=Path)
    p.add_argument('--jvm', action='append', default=[], type=Path)
    p.add_argument('--link', action='append', default=[], type=Path)
    p.add_argument('--device', action='append', nargs=2, metavar=('MODEL','FILE'), default=[])
    p.add_argument('--output', required=True, type=Path)
    p.add_argument('--remaining', type=Path, help='Write method descriptors without records, as probe input')
    args = p.parse_args()
    evidence = {'JVM': records(args.jvm), 'Release linkage': records(args.link)}
    groups = collections.defaultdict(list)
    for model, path in args.device:
        if model in evidence:
            raise ValueError('Reserved column name')
        groups[model].append(Path(path))
    for model, paths in groups.items():
        evidence[model] = records(paths)
    missing = []
    counts = collections.Counter()
    with args.api.open(encoding='utf-8-sig') as f, args.output.open('w', encoding='utf-8-sig', newline='') as out:
        entries = csv.DictReader(f)
        writer = csv.writer(out)
        writer.writerow([*entries.fieldnames, *evidence, 'First evidence'])
        for row in entries:
            if row['JVM lookup'] != 'signature present':
                raise ValueError('Unresolved reference, see API report')
            if row['kind'] != 'method':
                continue
            signature = row['class'], row['name'], row['descriptor']
            flags = {src: ''.join(sorted(data.get(signature, ()))) for src,data in evidence.items()}
            first = next((name for name,value in flags.items() if value), 'Unobserved')
            counts[first] += 1
            if first == 'Unobserved':
                missing.append('\t'.join(signature) + '\n')
            writer.writerow([*row.values(),*flags.values(),first])
    if args.remaining:
        args.remaining.write_text(''.join(missing))
    print('Methods', sum(counts.values()), 'unobserved', len(missing), dict(counts))


if __name__ == '__main__':
    main()
