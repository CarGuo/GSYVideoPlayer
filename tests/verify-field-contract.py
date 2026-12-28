#!/usr/bin/env python3
"""Check the public/protected v15 and v16 field contracts against local v17 AARs.

ConstantValue is the value inlined by a JVM compiler. Runtime initializers (including
enum objects) have no ConstantValue and are checked for linkage and access only.
"""
import argparse
import collections
import csv
import io
from pathlib import Path
import runpy
import struct
import zipfile

API = runpy.run_path(str(Path(__file__).with_name('verify-api.py')))
PUBLIC, PRIVATE, PROTECTED, STATIC, FINAL, VOLATILE = 1, 2, 4, 8, 16, 64
VERSIONS = ('15.0.0', '16.0.0')
TARGET = API['project_version']()
# gsyVideoPlayer-proxy_cache/build.gradle generates exactly this release label.
# Validate it against each artifact's version, never ignore BuildConfig constants.
VERSION_LABEL = ('shuyu/com/androidvideocache/BuildConfig', 'LIBRARY_VERSION', 'Ljava/lang/String;')
Field = collections.namedtuple('Field', 'flags constant')


def read_fields(data):
    """Also keep private declarations. They can hide an accessible superclass field."""
    stream = io.BytesIO(data)
    stream.seek(8)  # Magic and version are checked by verify-api.parse.

    def u2():
        return struct.unpack('>H', stream.read(2))[0]

    pool = [None] * u2()
    widths = {7: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    index = 1
    while index < len(pool):
        tag = stream.read(1)[0]
        if tag == 1:
            # JVM modified UTF-8 uses a two-byte NUL and UTF-16 surrogate pairs.
            raw = stream.read(u2()).replace(b'\xc0\x80', b'\0')
            pool[index] = raw.decode('utf-8', 'surrogatepass')
        elif tag == 8:
            pool[index] = u2()
        elif tag in (3, 4, 5, 6):
            # Preserve the exact floating-point bits, including signed zero.
            pool[index] = (tag, stream.read(8 if tag in (5, 6) else 4))
        else:
            stream.seek(widths[tag], 1)
        index += 2 if tag in (5, 6) else 1

    stream.seek(6, 1)  # access, this class, superclass
    stream.seek(2 * u2(), 1)  # interfaces
    fields = {}
    for _ in range(u2()):
        flags, name, descriptor = u2(), pool[u2()], pool[u2()]
        constant = None
        for _ in range(u2()):
            attribute, length = struct.unpack('>HI', stream.read(6))
            if pool[attribute] != 'ConstantValue':
                stream.seek(length, 1)
                continue
            if length != 2:
                raise ValueError('Invalid ConstantValue length')
            entry = pool[u2()]
            constant = pool[entry] if isinstance(entry, int) else entry
        fields[name, descriptor] = Field(flags, constant)
    return fields


def load(repo, version):
    classes, fields = {}, {}
    files = sorted(repo.glob(f'com/shuyu/gsyvideoplayer*/{version}/*.aar'))
    if version in VERSIONS and len(files) != 15:
        raise ValueError(f'{version} expected 15 reference artifacts, found {len(files)}')
    for path in files:
        with zipfile.ZipFile(path) as aar, zipfile.ZipFile(io.BytesIO(aar.read('classes.jar'))) as jar:
            for entry in jar.namelist():
                if not entry.endswith('.class'):
                    continue
                data = jar.read(entry)
                owner, access, bases, members = API['parse'](data)
                if owner in classes:
                    raise ValueError('Duplicate class ' + owner)
                classes[owner] = access, bases, members, path.parent.parent.name
                fields[owner] = read_fields(data)
    if not classes:
        raise ValueError(f'No {version} classes under {repo}')
    return classes, fields


def resolve(classes, fields, owner, name, descriptor):
    # JVMS 5.4.3.2: declaration, direct superinterfaces recursively, then superclass.
    pending, seen = [owner], set()
    while pending:
        current = pending.pop()
        if current in seen or current not in classes:
            continue
        seen.add(current)
        field = fields[current].get((name, descriptor))
        if field is not None:
            return current, field
        parent, *interfaces = classes[current][1]
        pending.append(parent)
        pending.extend(reversed(interfaces))
    return None, None


def compare(owner, resolved, expected, actual):
    old, new = expected.flags, actual.flags
    if not (new & (PUBLIC | PROTECTED)) or (old & PUBLIC and not new & PUBLIC):
        yield 'reduced visibility'
    elif old & PROTECTED and new & PROTECTED and owner.rpartition('/')[0] != resolved.rpartition('/')[0]:
        # Old non-subclass callers in the declaring package get IllegalAccessError.
        yield 'protected field moved out of package'
    if (old ^ new) & STATIC:
        yield 'static changed'
    if not old & FINAL and new & FINAL:
        yield 'no longer writable'
    if old & VOLATILE and not new & VOLATILE:
        yield 'volatile removed'


def describe(field):
    if field is None:
        return ''
    labels = [(PUBLIC, 'public'), (PRIVATE, 'private'), (PROTECTED, 'protected'),
              (STATIC, 'static'), (FINAL, 'final'), (VOLATILE, 'volatile')]
    text = ' '.join(label for mask, label in labels if field.flags & mask)
    if not field.flags & (PUBLIC | PRIVATE | PROTECTED):
        text = ('package ' + text).strip()
    value = field.constant
    if value is None:
        return text
    if isinstance(value, str):
        return f'{text} = {ascii(value)}'
    tag, raw = value
    number = struct.unpack({3: '>i', 4: '>f', 5: '>q', 6: '>d'}[tag], raw)[0]
    return f'{text} = {number!r}'


def verify(baseline, candidate):
    references = collections.defaultdict(dict)
    for version in VERSIONS:
        classes, fields = load(baseline, version)
        for (owner, kind, name, desc), _, module in API['api'](classes):
            if kind == 'field':
                references[module, owner, name, desc][version] = fields[owner][name, desc]
    current, declared = load(candidate, TARGET)
    rows = []
    for (module, owner, name, desc), versions in sorted(references.items()):
        resolved, field = resolve(current, declared, owner, name, desc)
        problems = []
        is_version = (owner, name, desc) == VERSION_LABEL
        if owner not in current:
            problems.append('missing class')
        elif not current[owner][0] & PUBLIC:
            problems.append('class no longer public')
        elif field is None:
            problems.append('missing field or changed descriptor')
        else:
            # JVM field references include the descriptor, but recompiled Java
            # callers bind by name first and can hit a new declaration instead.
            if owner != resolved and any(key[0] == name for key in declared[owner]):
                problems.append('inherited field hidden by different descriptor')
            if is_version and field.constant != f'. Version: {TARGET}':
                problems.append('incorrect release label')
            for version, expected in versions.items():
                for error in compare(owner, resolved, expected, field):
                    problems.append(f'{version} {error}')
                if is_version:
                    if expected.constant != f'. Version: {version}':
                        problems.append(f'{version} incorrect reference label')
                elif expected.constant != field.constant:
                    problems.append(f'{version} ConstantValue changed')
        status = ', '.join(problems) or ('version label verified' if is_version else 'compatible')
        rows.append([module, owner, name, desc, *(describe(versions.get(v)) for v in VERSIONS),
                     resolved or '', describe(field), status])
    for version in VERSIONS:
        members = [versions[version] for versions in references.values() if version in versions]
        if not members:
            raise ValueError(f'No {version} API fields found')
        count = sum(f.constant is not None for f in members)
        print(version, 'fields', len(members), 'with ConstantValue', count)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', required=True, type=Path)
    parser.add_argument('--candidate', required=True, type=Path)
    parser.add_argument('--csv', type=Path)
    args = parser.parse_args()
    rows = verify(args.baseline, args.candidate)
    if args.csv:
        with args.csv.open('w', encoding='utf-8-sig', newline='') as out:
            writer = csv.writer(out)
            writer.writerow(['module', 'class', 'field', 'descriptor', *VERSIONS,
                             'resolved owner', TARGET, 'result'])
            writer.writerows(rows)
    failed = [r for r in rows if r[-1] not in ('compatible', 'version label verified')]
    for row in rows:
        if row[-1] == 'version label verified':
            print('Release label verified', row[1] + '.' + row[2], TARGET)
    for row in failed:
        print(row[1] + '.' + row[2], row[3], row[-1])
    inherited = sum(bool(r[-3]) and r[-3] != r[1] for r in rows)
    print('Distinct fields', len(rows), 'inherited', inherited, 'incompatible', len(failed))
    if failed:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
