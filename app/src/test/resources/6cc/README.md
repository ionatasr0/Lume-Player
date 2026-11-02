Synthetic audio generated with tools/generate-6cc-fixtures.py (Python 3, ffmpeg, ffprobe).
No third-party music. .pcm = exact signed little-endian reference. .frames = first 42 bytes of FLAC metadata, u32le packet count, then u32le packet length and FLAC packet bytes. .flac = standard file. Control fixtures are three seconds of digital silence for muted device tests.
