#!/usr/bin/env python3
"""Refresh the offline viewer from SVG icon masters and native plot fixtures.

No packages, network access, watch connection, or production asset changes.
"""
import base64
import json
import struct
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
ASSET_ROOT = ROOT / 'dashboards/assets/466x466-active-2-round'
assets = {}
vectors = {}


def asset(key, path):
    raw = path.read_bytes()
    width, height = struct.unpack('>II', raw[16:24])
    # Legacy scene geometry still needs image dimensions. Only numeric clock
    # glyphs are embedded as bitmaps; an icon can never fall back to a PNG.
    data = 'data:image/png;base64,' + base64.b64encode(raw).decode() if key.startswith('face-clock/') else None
    assets[key] = [width, height, data]


ET.register_namespace('', 'http://www.w3.org/2000/svg')
allowed = {'svg', 'g', 'path', 'circle', 'ellipse', 'rect', 'line', 'polyline', 'polygon'}
for path in sorted((ROOT / 'shared/icons').glob('*.svg')):
    svg = ET.fromstring(path.read_text())
    for element in svg.iter():
        assert element.tag.rsplit('}', 1)[-1] in allowed, path
        assert not any(key.startswith('on') or 'href' in key for key in element.attrib), path
    attributes = {key: value for key, value in svg.attrib.items()
                  if key in {'fill', 'stroke', 'stroke-width', 'stroke-linecap', 'stroke-linejoin'}}
    vectors[path.stem] = {
        'viewBox': svg.get('viewBox'),
        'library': svg.get('data-icon-library'),
        'upstreamIcon': svg.get('data-upstream-icon'),
        'inkBox': [float(v) for v in svg.get('data-ink-box').split()],
        'attributes': attributes,
        'body': ''.join(ET.tostring(child, encoding='unicode') for child in svg)
    }
assert vectors


scenes = {}
names = ['pulse', 'outside', 'vitals', 'sleep', 'outside-forecast', 'vitals-trends', 'sleep-week']
for name in names:
    modes = ['detail'] if name in names[4:] else ['widget', 'detail']
    for mode in modes:
        for scenario in ['normal', 'missing']:
            records = json.loads((ROOT / f'tests/dashboard-snapshots/{name}-en-{scenario}-{mode}.json').read_text())
            compact = []
            for record in records:
                kind, p = record['kind'], record['params']
                if kind == 'FILL_RECT':
                    continue  # background and separators are owned by the shared viewer layout
                if kind == 'TEXT':
                    compact.append(['t', p['x'], p['y'], p['w'], p['h'], p['text_size'], p['color'], p['text'], bool(record.get('rowMoved'))])
                elif kind == 'IMG':
                    asset(p['src'], ASSET_ROOT / p['src'])
                    compact.append(['i', p['x'], p['y'], p['src'], bool(record.get('rowMoved'))])
                elif kind == 'CANVAS':
                    marks = []
                    for mark in record['draw']:
                        if mark['op'] == 'line':
                            marks.append([mark['x1'], mark['y1'], mark['x2'], mark['y2'], mark['color'], mark['line_width']])
                        else:
                            marks.append([mark['x'], mark['y'], mark['x'], mark['y'], mark['color'], 1])
                    compact.append(['c', p['x'], p['y'], marks])
            scenes[f'{name}-{scenario}-{mode}'] = compact

for scenario in ['normal', 'missing']:
    for period in ['1h', '6h', 'day']:
        records = json.loads((ROOT / f'tests/dashboard-snapshots/pulse-en-{scenario}-{period}-detail.json').read_text())
        # Reuse the same compact representation, including genuine fixture gaps.
        compact = []
        for record in records:
            p = record['params']
            if record['kind'] == 'TEXT':
                compact.append(['t', p['x'], p['y'], p['w'], p['h'], p['text_size'], p['color'], p['text'], bool(record.get('rowMoved'))])
            elif record['kind'] == 'IMG':
                asset(p['src'], ASSET_ROOT / p['src'])
                compact.append(['i', p['x'], p['y'], p['src'], bool(record.get('rowMoved'))])
            elif record['kind'] == 'CANVAS':
                marks = [[m['x1'], m['y1'], m['x2'], m['y2'], m['color'], m['line_width']] if m['op'] == 'line'
                         else [m['x'], m['y'], m['x'], m['y'], m['color'], 1] for m in record['draw']]
                compact.append(['c', p['x'], p['y'], marks])
        scenes[f'pulse-{scenario}-{period}-detail'] = compact

for path in (ASSET_ROOT / 'icons').glob('*.png'):
    asset('icons/' + path.name, path)
for name in ['normal', 'aod']:
    for digit in ['0', '1', '2', '4', 'colon']:
        asset(f'face-clock/{name}/{digit}', ROOT / f'faces/home/assets/466x466-active-2-round/clock/{name}/{digit}.png')
for name in ['heart', 'steps']:
    asset(f'face/{name}', ROOT / f'faces/home/assets/466x466-active-2-round/icons/{name}.png')
asset('face/battery', ROOT / 'faces/everyday/assets/466x466-active-2-round/icons/battery.png')

fragment = (HERE / 'watchface-rework.template.html').read_text()
fragment = fragment.replace('__ASSETS__', json.dumps(assets, separators=(',', ':')))
fragment = fragment.replace('__SCENES__', json.dumps(scenes, separators=(',', ':'), ensure_ascii=False))
fragment = fragment.replace('__VECTORS__', json.dumps(vectors, separators=(',', ':'), ensure_ascii=False))
fragment = fragment.replace('__ICON_SPACING__', (ROOT / 'shared/icon-spacing.json').read_text())
manifest = json.loads((ROOT / 'shared/icons/tabler-source.json').read_text())
notice = {key: manifest[key] for key in ['library', 'style', 'version', 'commit', 'license']}
notice['text'] = (ROOT / 'shared/icons' / manifest['license_file']).read_text()
fragment = fragment.replace('__ICON_LICENSE__', json.dumps(notice, separators=(',', ':'), ensure_ascii=False))
assert len(fragment.encode()) < 1_000_000
(HERE / 'watchface-rework.html').write_text(fragment)
print(f'Updated viewer: {len(scenes)} scenes, {len(vectors)} SVG icons, {len(fragment.encode()):,} bytes')
