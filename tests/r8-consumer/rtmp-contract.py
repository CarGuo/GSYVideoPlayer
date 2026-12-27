#!/usr/bin/env python3
"""17.0.0. Local-only RTMP play and publish API checks for the installed playback lab."""
import argparse
import contextlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import random
import re
import socket
import struct
import subprocess
import tempfile
import threading
import time

MEDIA = Path(__file__).resolve().parents[2] / 'app/src/main/res/raw/test.mp4'
HOST = '127.0.0.1'


def command(*args):
    return subprocess.check_output(list(map(str, args)), timeout=30)


def block(data):
    return struct.pack('>I', len(data)) + data


def fixture():
    def remux(*args):
        return command('ffmpeg', '-v', 'error', '-i', MEDIA, '-t', '1.5', '-c', 'copy', *args, 'pipe:1')
    info = json.loads(command('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                              'stream=width,height', '-of', 'json', MEDIA))['streams'][0]
    v = remux('-an', '-bsf:v', 'h264_mp4toannexb', '-f', 'h264')
    a = remux('-vn', '-f', 'adts')
    packets = []
    frame = 0
    sps = None
    for unit in re.split(b'\\x00\\x00(?:\\x00)?\\x01', v):
        if not unit:
            continue
        kind = unit[0] & 31
        annex = bytes([0,0,0,1]) + unit
        if kind == 7:
            sps = annex
        elif kind == 8:
            assert sps, 'PPS without SPS'
            packets.append((round(frame*1000/30), True, sps + annex))
            sps = None
        elif kind in (1, 5):
            packets.append((round(frame*1000/30), True, annex))
            frame += 1
    index = 0
    while a:
        size = ((a[3] & 3) << 11) | (a[4] << 3) | (a[5] >> 5)
        assert 7 <= size <= len(a) and a[1] & 1
        profile, freq, channels = (a[2] >> 6) + 1, (a[2] >> 2) & 15, ((a[2]&1)<<2) | (a[3]>>6)
        assert freq == 4
        if index == 0:
            packets.append((0, False, struct.pack('>H', profile<<11 | freq<<7 | channels<<3)))
        packets.append((round(index * 1024000 / 44100), False, a[7:size]))
        index += 1
        a = a[size:]
    packets.sort(key=lambda p: p[0])
    return block(remux('-f', 'flv')) + struct.pack('>III', info['width'], info['height'], len(packets)) + b''.join(
        struct.pack('>?I', video, time_ms) + block(payload) for time_ms, video, payload in packets)


def test(args, work):
    adb = ['adb', '-s', args.serial]
    def device(*cmd):
        return command(*adb, *cmd).decode().strip()
    payload = fixture()
    class Server(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path != '/fixture':
                return self.send_error(404)
            self.send_response(200)
            self.send_header('Content-Length', str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)

    with contextlib.ExitStack() as resources:
        server = resources.enter_context(ThreadingHTTPServer((HOST, 0), Server))
        threading.Thread(target=server.serve_forever, daemon=True).start()
        resources.callback(server.shutdown)
        ports = []
        while len(ports) < 3:
            with socket.socket() as hold:
                hold.bind((HOST, 0))
                port = hold.getsockname()[1]
                if port not in ports:
                    ports.append(port)
        occupied = device('reverse', '--list')
        base = next(b for b in range(28400, 29000, 5)
                    if all(f'tcp:{b+i}' not in occupied for i in range(5)))
        for i, port in enumerate((ports[0], server.server_port, *ports[1:])):
            device('reverse', '--no-rebind', f'tcp:{base+i}', f'tcp:{port}')
            resources.callback(device, 'reverse', '--remove', f'tcp:{base+i}')
        def listener(port, *opts):
            url = f'rtmp://{HOST}:{port}/live/test'
            proc = subprocess.Popen(['ffmpeg','-loglevel','error','-nostdin',
                *(url if x=='URL' else str(x) for x in opts)], stdout=subprocess.DEVNULL)
            def close():
                if proc.poll() is None:
                    proc.terminate()
                    try:
                        proc.wait(timeout=2)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()
            resources.callback(close)
            return proc
        sender = listener(ports[0], '-stream_loop','-1','-re','-i',MEDIA,'-c','copy','-f','flv','-listen','1','URL')
        files = [work/'publish.flv',work/'mux.flv']
        receivers = [listener(port,'-listen','1','-i','URL','-c','copy','-f','flv',file)
                     for port,file in zip(ports[1:],files)]
        time.sleep(.6)
        assert all(p.poll() is None for p in [sender,*receivers])
        marker = random.randrange(1,2**30)
        device('shell','am','start','-W','-n',args.package+'/com.shuyu.gsy.fulltest.RtmpContractActivity',
               '--ei','run',str(marker),'--ei','port',str(base))
        for _ in range(80):
            key = f'RTMP {marker}'
            result = device('shell','content','read','--uri','content://' + args.package + '.results/last')
            if result == key + ' FAIL':
                report = device('logcat','-d','-s','GSYRtmpContract:I')
                raise AssertionError(result + ' ' + report[-1400:])
            if result == key + ' PASS':
                print(result)
                break
            time.sleep(.5)
        else:
            raise TimeoutError('RTMP activity did not report completion')
        for file, proc in zip(files, receivers):
            assert proc.wait(timeout=8)==0, file.name
            tracks = json.loads(command('ffprobe','-v','error','-count_packets','-show_entries',
                                        'stream=codec_name,nb_read_packets','-of','json',file))['streams']
            counts = {s['codec_name']:int(s['nb_read_packets']) for s in tracks}
            assert counts['h264']>5 and counts['aac']>5,counts
            print('PASS',file.name,counts)

if __name__ == '__main__':
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--serial',required=True)
    cli.add_argument('--package',default='com.shuyu.gsy.fulltest')
    with tempfile.TemporaryDirectory() as d:
        test(cli.parse_args(),Path(d))
