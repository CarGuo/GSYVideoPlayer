#!/usr/bin/env python3
"""17.0.0. Exercise the installed, isolated playback lab and optionally save its debug observations."""
import argparse
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time

RTMP = Path(__file__).resolve().parents[1] / 'r8-consumer' / 'rtmp-contract.py'


def run(args):
    def adb(*cmd):
        return subprocess.check_output(['adb', '-s', args.serial, *cmd], timeout=30, text=True).strip()

    def pid():
        value = adb('shell', 'pidof', args.package)
        if not value.isdecimal():
            raise RuntimeError('Expected a single playback lab process')
        return value

    def logs(process, tag):
        return adb('logcat', '-d', '--pid=' + process, '-s', tag + ':I')

    def start(activity, tag, cold=False):
        marker = str(1 + secrets.randbelow(2**30))
        name = args.package + '/com.shuyu.gsy.fulltest.' + activity
        adb('shell', 'am', 'start', *(['-S'] if cold else []), '-W', '-n', name, '--ei', 'run', marker)
        process = pid()
        deadline = time.monotonic() + 40
        test = 'GL' if activity == 'RenderLabActivity' else 'IJK'
        key = test + ' ' + marker
        while time.monotonic() < deadline:
            status = adb('shell', 'content', 'read', '--uri', 'content://' + args.package + '.results/last')
            if status == key + ' FAIL':
                details = logs(process, tag).splitlines()
                raise RuntimeError(status + ' ' + ' '.join(details[-12:]))
            if status == key + ' PASS':
                if pid() != process:
                    raise RuntimeError('Host changed during ' + test)
                print(status, flush=True)
                return process
            time.sleep(.35)
        raise TimeoutError(activity + ' did not complete')

    def collect():
        if args.output is None:
            return
        if pid() != process:
            raise RuntimeError('Lab process changed during observation')
        for line in logs(process, 'GSYMethod').splitlines():
            if 'GSYMethod: ' in line:
                item = line.split('GSYMethod: ', 1)[1]
                if not re.fullmatch(r'[NIR]\t[\w/$]+\t[^\t]+\t\([^\t]*\).+', item):
                    raise ValueError('Invalid method event')
                events.add(item)

    events = set()
    process = start('RenderLabActivity', 'GSYRenderLab', cold=True)
    collect()
    subprocess.run([sys.executable,'-B',str(RTMP),'--serial',args.serial,'--package',args.package], check=True)
    collect()
    for _ in range(args.ijk_runs):
        start('IjkContractActivity', 'GSYDriverLab')
        collect()
    if args.output is not None:
        if not events:
            raise RuntimeError('No probe events. Build the debug lab with -PgsyDeviceTargets')
        with args.output.open('x', encoding='utf-8') as stream:
            for event in sorted(events):
                print(event, file=stream)
        print('Device methods', len({line.partition('\t')[2] for line in events}))


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--serial', required=True)
    cli.add_argument('--package', default='com.shuyu.gsy.fulltest')
    cli.add_argument('--output', type=Path, help='New TSV, only for debug probe builds')
    cli.add_argument('--ijk-runs', type=int, default=1)
    args = cli.parse_args()
    if not re.fullmatch(r'com\.shuyu\.gsy\.fulltest(?:\.[a-zA-Z][a-zA-Z0-9_]*)*', args.package):
        cli.error('Use the playback lab package')
    if args.ijk_runs < 1:
        cli.error('Use a positive number of IJK runs')
    run(args)
