#!/usr/bin/env python3
"""17.0.0. Compare the union of published JVM APIs, including inherited public/protected members.
Run against immutable local reference repositories. No SDK or artifact downloads.
"""
import argparse, collections, csv, hashlib, io, json, re, struct, zipfile
from pathlib import Path

def parse(data, include_bridges=False):
    reader = io.BytesIO(data)
    def u2():
        return struct.unpack('>H', reader.read(2))[0]
    if reader.read(4) != b'\xca\xfe\xba\xbe':
        raise ValueError('Invalid JVM class')
    reader.seek(8)
    index, count, pool = 1, u2(), {}
    widths = {3:4,4:4,5:8,6:8,8:2,9:4,10:4,11:4,12:4,15:3,16:2,17:4,18:4,19:2,20:2}
    while index < count:
        tag = reader.read(1)[0]
        if tag == 1:
            pool[index] = reader.read(u2()).decode('utf8', 'replace')
        elif tag == 7:
            pool[index] = u2()
        else:
            reader.seek(widths[tag], 1)
        index += 2 if tag in (5,6) else 1
    def cls():
        token = u2()
        return pool[pool[token]] if token else None
    access, owner, parent = u2(), cls(), cls()
    bases = [parent] + [cls() for _ in range(u2())]
    entries = {}
    for kind in ('field','method'):
        for _ in range(u2()):
            flags, name, desc = u2(), pool[u2()], pool[u2()]
            if flags & 5 and (not flags & 0x1000 or (include_bridges and kind == "method" and flags & 0x40)):
                entries[(kind,name,desc)] = flags
            for _ in range(u2()):
                reader.seek(struct.unpack('>HI', reader.read(6))[1], 1)
    return owner, access, bases, entries

def load(files, include_bridges=False):
    classes = {}
    for path in sorted(files):
        with zipfile.ZipFile(path) as aar:
            with zipfile.ZipFile(io.BytesIO(aar.read('classes.jar'))) as jar:
                for entry in jar.namelist():
                    if not entry.endswith('.class'):
                        continue
                    owner, access, bases, entries = parse(jar.read(entry), include_bridges)
                    if owner in classes:
                        raise ValueError('Duplicate class ' + owner)
                    classes[owner] = access, bases, entries, path.stem.rsplit('-',1)[0]
    if not classes:
        raise ValueError('No API reference classes found')
    return classes

def api(classes):
    for owner,(flags,bases,members,module) in classes.items():
        if not flags & 1 or flags & 0x1000 or re.search(r'\$\d+|\$\$|/ComposableSingletons\$',owner):
            continue
        yield (owner,'class','',''), flags, module
        for key, access in members.items():
            yield (owner,*key), access, module

def check(classes, key, flags):
    owner, kind, name, desc = key
    if owner not in classes:
        return 'missing type'
    pending, seen = [owner], set()
    while pending:
        current = pending.pop()
        if current in seen or current not in classes:
            continue
        seen.add(current)
        access, bases, members, _ = classes[current]
        found = access if kind == 'class' else members.get((kind,name,desc))
        if found is not None:
            if flags & 1 and not found & 1:
                return 'visibility'
            if kind != 'class' and (found ^ flags) & 8:
                return 'static'
            if kind == 'class' and (found ^ flags) & 0x200:
                return 'interface'
            if (found & ~flags) & 0x410:
                return 'now final or abstract'
            return 'signature present'
        if name != '<init>':
            pending.extend(bases)
    return 'missing member'

def abstract_additions(reference, current):
    """An old implementation cannot supply new abstract methods. JVM lookup alone
    only checks callers of old signatures and misses this AbstractMethodError."""
    for owner, (flags, _, members, _) in current.items():
        if owner not in reference or not reference[owner][0] & 1 or not flags & 0x400:
            continue
        for key, access in members.items():
            if key[0] == 'method' and access & 0x400:
                # A declaration may have moved from an inherited type.
                if check(reference, (owner, *key), access) == 'missing member':
                    yield owner, key[1], key[2]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', type=Path, required=True)
    parser.add_argument('--candidate', type=Path)
    parser.add_argument('--csv', type=Path, required=True)
    args = parser.parse_args()
    references = collections.defaultdict(dict)
    current = load(args.candidate.glob('com/shuyu/gsyvideoplayer*/17.0.0/*.aar'), include_bridges=True) if args.candidate else {}
    additions = collections.defaultdict(list)
    for v in ('15.0.0','16.0.0'):
        files = list(args.baseline.glob(f'com/shuyu/gsyvideoplayer*/{v}/*.aar'))
        if len(files) != 15:
            raise ValueError(f'{v} expected 15 reference artifacts, found {len(files)}')
        baseline = load(files)
        for member in abstract_additions(baseline, current):
            additions[member].append(v)
        for key,flags,module in api(baseline):
            references[key][v] = flags,module
    report = collections.Counter()
    with args.csv.open('w', encoding='utf-8-sig', newline='') as out:
        writer = csv.writer(out)
        writer.writerow(['module','class','kind','name','descriptor','reference','access','JVM lookup'])
        for key,versions in sorted(references.items()):
            flags, module = list(versions.values())[-1]
            results = {check(current,key,f) for f,_ in versions.values()}
            problem = ', '.join(sorted(results-{'signature present'})) or 'signature present'
            writer.writerow([module,*key,'+'.join(versions),'public' if flags & 1 else 'protected',problem])
            report[module,problem] += 1
    for m in sorted({m for m,_ in report}):
        print(m, report[m,'signature present'], '/',sum(n for (module,_),n in report.items() if m == module))
    count = sum(n for (_,r),n in report.items() if r != 'signature present')
    print('Declared API entries',len(references),'unresolved',count)
    for (owner,name,desc),versions in sorted(additions.items()):
        print('New abstract method', owner + '.' + name + desc, 'affects', '+'.join(versions))
    if count or additions:
        raise SystemExit(1)

if __name__ == '__main__':
    main()
