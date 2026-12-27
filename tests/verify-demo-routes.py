#!/usr/bin/env python3
"""17.0.0. Verify routes, mode dispatch, language resources and session isolation in the shipping Demo."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main'
PKG = 'com.example.gsyvideoplayer'
JAVA = APP / 'java' / PKG.replace('.', '/')
NS = '{http://schemas.android.com/apk/res/android}'
SCREENS = {
    'open_view': 'session.StandardViewActivity',
    'open_compose': 'session.StandardComposeActivity',
    'short_feed': 'compose.host.VerticalShortVideoComposeActivity',
    'open_widget': 'session.WidgetActivity',
    'open_compose_widgets': 'session.ComposeWidgetsActivity',
    'open_list_detail': 'session.ListDetailActivity',
    'open_toolkit': 'session.ToolkitActivity',
    'open_cast': 'session.cast.CastActivity',
}
MODES = {
    'session.effects.EffectsActivity': ['gl', 'ads', 'danmaku'],
    'session.media.MediaActivity': ['source', 'cache', 'subtitles', 'tracks', 'codec'],
    'session.library.LibraryActivity': ['playlist', 'multi', 'popup', 'tv', 'fold', 'web'],
}

def check(ok, detail):
    if not ok:
        raise AssertionError(detail)

def read_strings(folder):
    return {node.attrib['name']: ''.join(node.itertext()).strip()
            for path in (APP / 'res' / folder).glob('*.xml')
            for node in ET.parse(path).getroot().findall('string')}

def main():
    expected = {key: (PKG + '.' + value, '') for key, value in SCREENS.items()}
    for target, modes in MODES.items():
        body = (JAVA / (target.replace('.', '/') + '.kt')).read_text()
        for mode in modes:
            check(re.search(r'\b' + mode.upper() + r'\b', body), (target, mode))
            expected['open_' + mode] = (PKG + '.' + target, mode)
    src = (JAVA / 'MainActivity.kt').read_text()
    links = re.findall(r'launch\(R.id.(\w+), ([\w.]+)::class.java(?:, "(\w+)")?\)', src)
    actual = {k: (target, mode) for k,target,mode in links}
    check(actual == expected and len(links) == len(expected), expected.items() ^ actual.items())
    check('putExtra("engine", engine.name)' in src and 'putExtra("mode", mode)' in src, 'Missing screen arguments')
    manifest = {PKG + a.attrib[NS+'name'] for a in ET.parse(APP / 'AndroidManifest.xml').findall('application/activity')}
    check(manifest == {PKG + '.MainActivity'} | {t for t,_ in expected.values()}, 'Manifest and routes differ')
    labels = read_strings('values'), read_strings('values-zh-rCN')
    buttons = list(ET.parse(APP / 'res/layout/activity_main.xml').iter('Button'))
    ids = [node.attrib[NS+'id'].split('/')[-1] for node in buttons]
    check(set(ids) == set(expected) | {'open_engine'} and len(set(ids)) == len(ids), ids)
    for button in buttons:
        key = button.attrib[NS+'text'].split('/')[-1]
        check(all(lang.get(key) for lang in labels), f'Untranslated entry {key}')
    for path in JAVA.rglob('*.kt'):
        text = path.read_text()
        check(not re.search(r'\b(GSYVideoManager|PlayerFactory|CacheFactory|IjkExo2MediaPlayer)\b', text), path)
    for cls in ('Media3Engine', 'IjkPlaybackEngine', 'SystemPlaybackEngine', 'AliPlaybackEngine'):
        check(cls in (JAVA/'session/SessionDemoActivity.kt').read_text(), f'Missing engine {cls}')
    print(f'Demo: {len(expected)} entries, engine picker, {len(manifest)-1} screens and two languages verified')

if __name__ == '__main__':
    main()
