#!/usr/bin/env python3
"""Dependency-free static inspection of a Windows PE installer; never executes it."""
from __future__ import annotations
import argparse, hashlib, json, struct
from pathlib import Path

MARKERS = {
    'Electron': (b'electron', b'electron.asar'),
    'Chromium': (b'chromium', b'chrome_elf', b'libcef'),
    'ASAR': (b'app.asar', b'asar'),
    'Node.js': (b'node.dll', b'node.exe', b'NODE_MODULE_VERSION'),
    'Native Node modules': (b'.node', b'napi', b'node-gyp'),
    'V8': (b'v8_context', b'snapshot_blob', b'v8'),
    'WebView2': (b'WebView2', b'msedgewebview2'),
    'Installer frameworks': (b'nsis', b'nullsoft', b'inno setup', b'squirrel'),
    'Android indicators': (b'androidmanifest.xml', b'classes.dex', b'libart.so'),
}
LIKELY_PATHS = ['resources/app.asar', 'resources/app', 'resources.pak', 'locales/', 'chrome_100_percent.pak', 'chrome_200_percent.pak', 'icudtl.dat', 'v8_context_snapshot.bin', 'snapshot_blob.bin', 'node.dll', 'ffmpeg.dll', 'chrome_elf.dll', 'Antigravity.exe']

def pe_metadata(data: bytes) -> dict:
    if len(data) < 0x40 or data[:2] != b'MZ': return {'is_pe': False, 'reason': 'Missing MZ header'}
    off = struct.unpack_from('<I', data, 0x3C)[0]
    if off + 24 > len(data) or data[off:off+4] != b'PE\0\0': return {'is_pe': False, 'reason': 'Missing PE signature'}
    machine, sections, timestamp, _, _, optional_size, characteristics = struct.unpack_from('<HHIIIHH', data, off + 4)
    return {'is_pe': True, 'machine': {0x8664:'x64', 0xAA64:'ARM64', 0x14C:'x86'}.get(machine, hex(machine)), 'section_count': sections, 'timestamp_unix': timestamp, 'optional_header_size': optional_size, 'characteristics': hex(characteristics)}

def main() -> None:
    p = argparse.ArgumentParser(); p.add_argument('installer', type=Path); p.add_argument('--out', type=Path, required=True); a = p.parse_args()
    a.out.mkdir(parents=True, exist_ok=True); h = hashlib.sha256(); counts = {k:0 for k in MARKERS}; examples = {k:[] for k in MARKERS}; overlap = b''
    with a.installer.open('rb') as f:
        while True:
            chunk = f.read(1024*1024)
            if not chunk: break
            h.update(chunk); blob = overlap + chunk; low = blob.lower()
            for name, markers in MARKERS.items():
                for marker in markers:
                    n = low.count(marker.lower())
                    if n:
                        counts[name] += n
                        if len(examples[name]) < 12: examples[name].append(marker.decode('ascii','replace'))
            overlap = blob[-128:]
    with a.installer.open('rb') as f: header = f.read(4096)
    report = {'installer':a.installer.name,'size_bytes':a.installer.stat().st_size,'sha256':h.hexdigest(),'pe':pe_metadata(header),'static_marker_counts':counts,'marker_examples':examples,'likely_runtime_files_to_check_in_archive':LIKELY_PATHS,'limitations':['String markers are heuristic evidence, not proof of a runtime.','The installer was not executed and no files were extracted.','A 7-Zip listing, if present, is included separately.','This cannot establish whether desktop UI code can run on Android.']}
    (a.out/'static-analysis.json').write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
    lines = ['# Static installer analysis','',f"File: {a.installer.name}",f"Size: {a.installer.stat().st_size:,} bytes",f"SHA-256: {h.hexdigest()}",f"PE: {json.dumps(report['pe'],ensure_ascii=False)}",'','## Runtime marker counts','']
    lines += [f'- {k}: {counts[k]}' for k in MARKERS]
    lines += ['','Markers are clues only. Confirm archive contents using archive-listing.txt. The next step is a clean-room Android implementation of compatible features, not a binary transplant of the Windows application.']
    (a.out/'static-analysis.md').write_text('\n'.join(lines)+'\n',encoding='utf-8')

if __name__ == '__main__': main()
