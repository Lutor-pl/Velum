#!/usr/bin/env python3
# Velum
# Copyright © 2026 Lutor (https://github.com/Lutor-pl)
#
# Baut die Offline-Kartendaten der App aus freien Quellen:
#   Natural Earth (gemeinfrei)   – Länder, Regionen, Seen, Flüsse
#   GeoNames (CC BY 4.0)         – Orte ab 10.000 Einwohnern
# Aufruf: build_map_data.py <ordner-mit-quelldaten> <ziel: app/src/main/assets/map>
#
# Format je .bin-Datei (Little Endian):
#   "IMAP" u8 version u8 typ(1=Flächen,2=Linien) varint anzahl
#   je Objekt: str name, str code, 4×zigzag-varint bbox (Grad×1000), varint teile,
#              je Teil: varint punkte, dann zigzag-varint-Deltas (lon, lat) in Grad×1000
import json, os, struct, sys, zipfile, io

Q = 1000

def varint(n, out):
    while True:
        b = n & 0x7F; n >>= 7
        if n: out.append(b | 0x80)
        else: out.append(b); return

def zz(n): return (n << 1) ^ (n >> 63)

def sstr(s, out):
    b = (s or '').encode('utf-8')[:65535]
    out += struct.pack('<H', len(b)); out += b

def parts(g, kind):
    if not g: return []
    t, c = g['type'], g['coordinates']
    if kind == 1:
        if t == 'Polygon': return c
        if t == 'MultiPolygon': return [r for p in c for r in p]
    else:
        if t == 'LineString': return [c]
        if t == 'MultiLineString': return c
    return []

def write_layer(path, features, kind, name_of, code_of):
    out = bytearray(b'IMAP'); out += bytes([1, kind])
    items = []
    for f in features:
        ps = []
        for ring in parts(f['geometry'], kind):
            pts, last = [], None
            for x, y in ring:
                p = (round(x * Q), round(y * Q))
                if p != last: pts.append(p); last = p
            if len(pts) >= (3 if kind == 1 else 2): ps.append(pts)
        if ps: items.append((f['properties'], ps))
    varint(len(items), out)
    for props, ps in items:
        sstr(name_of(props), out); sstr(code_of(props), out)
        xs = [x for p in ps for x, _ in p]; ys = [y for p in ps for _, y in p]
        for v in (min(xs), min(ys), max(xs), max(ys)): varint(zz(v), out)
        varint(len(ps), out)
        for p in ps:
            varint(len(p), out); px = py = 0
            for x, y in p:
                varint(zz(x - px), out); varint(zz(y - py), out); px, py = x, y
    open(path, 'wb').write(out)
    print(os.path.basename(path), len(items), 'Objekte', round(len(out) / 1e6, 2), 'MB')

def load(src, name): return json.load(open(os.path.join(src, name + '.geojson'), encoding='utf-8'))['features']

def main(src, dst):
    os.makedirs(dst, exist_ok=True)
    cname = lambda p: p.get('NAME_DE') or p.get('NAME') or ''
    write_layer(f'{dst}/countries_low.bin', load(src, 'ne_50m_admin_0_countries'), 1, cname, lambda p: p.get('ADM0_A3', ''))
    write_layer(f'{dst}/countries.bin', load(src, 'ne_10m_admin_0_countries'), 1, cname, lambda p: p.get('ADM0_A3', ''))
    write_layer(f'{dst}/regions.bin', load(src, 'ne_10m_admin_1_states_provinces'), 1,
                lambda p: p.get('name_de') or p.get('name') or '', lambda p: p.get('adm0_a3', ''))
    write_layer(f'{dst}/lakes_low.bin', load(src, 'ne_50m_lakes'), 1, lambda p: p.get('name') or '', lambda p: '')
    write_layer(f'{dst}/lakes.bin', load(src, 'ne_10m_lakes'), 1, lambda p: p.get('name') or '', lambda p: '')
    write_layer(f'{dst}/rivers.bin', load(src, 'ne_10m_rivers_lake_centerlines'), 2, lambda p: p.get('name') or '', lambda p: '')

    # Orte: GeoNames ab 10.000 Einwohnern, deutsche Namen aus Natural Earth, wo vorhanden
    de, near = {}, {}
    for f in load(src, 'ne_10m_populated_places'):
        p = f['properties']
        if not p.get('NAME_DE'): continue
        if p.get('GEONAMESID'): de[str(int(p['GEONAMESID']))] = p['NAME_DE']
        # Ersatz, falls die GeoNames-Nummer in Natural Earth nicht stimmt: gleicher Name in der Nähe
        lon, lat = f['geometry']['coordinates']
        for n in {p.get('NAME'), p.get('NAMEASCII'), p.get('NAME_EN')}:
            if n: near.setdefault(n, []).append((lon, lat, p['NAME_DE']))
    def german(r):
        if r[0] in de: return de[r[0]]
        for n in (r[1], r[2]):
            for lon, lat, d in near.get(n, []):
                if abs(lon - float(r[5])) < 0.3 and abs(lat - float(r[4])) < 0.3: return d
        return r[1]
    with zipfile.ZipFile(os.path.join(src, 'cities5000.zip')) as z:
        lines = io.TextIOWrapper(z.open('cities5000.txt'), encoding='utf-8').read().splitlines()
    rows = []
    for l in lines:
        r = l.split('\t')
        pop = int(r[14] or 0)
        if pop < 10000: continue
        rows.append((german(r), float(r[4]), float(r[5]), pop, r[8]))
    rows.sort(key=lambda t: -t[3])
    out = bytearray(b'IMAP'); out += bytes([1, 3]); varint(len(rows), out)
    for n, lat, lon, pop, cc in rows:
        sstr(n, out); sstr(cc, out)
        out += struct.pack('<iii', round(lon * 10000), round(lat * 10000), pop)
    open(f'{dst}/places.bin', 'wb').write(out)
    print('places.bin', len(rows), 'Orte', round(len(out) / 1e6, 2), 'MB')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
