"""Memory-only synthetic vectors; Python 3 + ffmpeg. Never plays audio.

The original signed PCM is retained as the independent sample oracle. These
full-scale fixtures are for automated capture tests, not physical listening.
"""
from pathlib import Path
import gzip
import hashlib
import json
import math
import random
import subprocess

out = Path(__file__).resolve().parents[1] / 'app/src/test/resources/flac'
manifest = {}
for bits, rate in ((16, 44100), (24, 48000)):
    rng = random.Random(5800 + bits)
    maximum = (1 << (bits - 1)) - 1
    minimum = -(1 << (bits - 1))
    edges = (minimum, minimum + 1, -1, 0, 1, maximum - 1, maximum, 0)
    pcm = bytearray()
    for i in range(rate + 17):
        # Rails, one-LSB samples, silence, LPC-friendly correlated sine and noise.
        if i < 512:
            left, right = edges[i % 8], edges[(i + 3) % 8]
        elif i < 4096:
            left = right = 0
        else:
            left = round(math.sin(i * 2 * math.pi * 431 / rate) * maximum * .6)
            right = round(left * .8 + rng.uniform(-.05, .05) * maximum)
        for value in (left, right):
            pcm.extend(value.to_bytes(bits // 8, 'little', signed=True))
    name = f'recovery-{bits}-{rate}'
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', f's{bits}le', '-ar', str(rate),
                    '-ac', '2', '-i', 'pipe:0', '-c:a', 'flac', '-compression_level', '8',
                    str(out / (name + '.flac'))], input=pcm, check=True)
    (out / (name + '.pcm.gz')).write_bytes(gzip.compress(bytes(pcm), mtime=0))
    manifest[name] = {'bits': bits, 'rate': rate, 'channels': 2, 'frames': rate + 17,
                      'pcm_sha256': hashlib.sha256(pcm).hexdigest()}
(out / 'recovery-manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
