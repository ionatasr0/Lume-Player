#!/usr/bin/env python3
"""Regenerate the original test audio with FFmpeg; not required to run tests."""
from pathlib import Path
import struct
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parent
SYNCED = '[00:00.000] A onda começa\n[00:00.100] Um som só nosso'
PLAIN = 'Coração tranquilo\nA música continua'


def audio(path, codec, *options):
    subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-f', 'lavfi',
                    '-i', 'sine=frequency=440:sample_rate=44100:duration=0.25',
                    '-c:a', codec, *options, '-y', str(path)], check=True)


def syncsafe(n):
    return bytes([(n >> 21) & 127, (n >> 14) & 127, (n >> 7) & 127, n & 127])


def id3(name, payload, mpeg, version=3):
    size = syncsafe(len(payload)) if version == 4 else struct.pack('>I', len(payload))
    frame = name.encode() + size + b'\0\0' + payload
    return b'ID3' + bytes([version, 0, 0]) + syncsafe(len(frame)) + frame + mpeg


for name, codec, text, key in [
    ('flac-synced.flac', 'flac', SYNCED, 'LYRICS'),
    ('flac-plain.flac', 'flac', PLAIN, 'UNSYNCEDLYRICS'),
    ('vorbis-synced.ogg', 'libvorbis', SYNCED, 'LYRICS'),
    ('opus-plain.opus', 'libopus', PLAIN, 'LYRICS'),
]:
    audio(ROOT / name, codec, '-metadata', key + '=' + text)

with tempfile.TemporaryDirectory() as folder:
    path = Path(folder) / 'audio.mp3'
    audio(path, 'libmp3lame', '-write_xing', '0', '-id3v2_version', '0')
    mpeg = path.read_bytes()
    # v2.3 supports Latin-1/UTF-16; use standard encodings in the fixtures.
    (ROOT / 'mp3-uslt.mp3').write_bytes(id3('USLT', b'\x00por\0' + PLAIN.encode('latin1'), mpeg))
    cues = b'\x00por\x02\x01\0'
    for ms, line in [(0, 'A onda começa'), (100, 'Um som só nosso')]:
        cues += line.encode('latin1') + b'\0' + struct.pack('>I', ms)
    (ROOT / 'mp3-sylt.mp3').write_bytes(id3('SYLT', cues, mpeg))
    (ROOT / 'mp3-uslt-utf16.mp3').write_bytes(id3('USLT', b'\x01por\xff\xfe\0\0' + PLAIN.encode('utf-16'), mpeg, 4))
