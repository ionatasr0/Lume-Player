"""Guardrails for the new native playback module; can run without Android SDK."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
ENGINE = ROOT / 'onda-audio-engine' / 'src' / 'main' / 'kotlin'
API = ROOT / 'onda-audio-api' / 'src' / 'main' / 'kotlin'
SMOKE = ROOT / 'onda-audio-smoke' / 'src' / 'main' / 'kotlin'

class AudioEngineIsolationTest(unittest.TestCase):
    def test_kotlin_only(self):
        for directory in (ENGINE, API, SMOKE):
            self.assertTrue(list(directory.rglob('*.kt')), str(directory))
            self.assertFalse(list(directory.rglob('*.java')), str(directory))

    def test_no_legacy_references_in_isolated_modules(self):
        banned = ('MainActivity', 'LibraryEngine', 'NativeMusicFiles', 'WebView',
                  'PlaybackService', 'DspConfigStore', 'AudioLabBackend', 'OndaSettings')
        for directory in (ENGINE, API, SMOKE):
            for path in directory.rglob('*.kt'):
                source = path.read_text(encoding='utf-8')
                # Documentation and UI strings may mention retired classes.
                # Reject actual Kotlin usage/imports instead of substring matches.
                statements = '\\n'.join(
                    line.split('//', 1)[0] for line in source.splitlines()
                    if not line.lstrip().startswith(('*', '/*', '//'))
                )
                for name in banned:
                    import re
                    self.assertIsNone(re.search(r'\\b' + name + r'\\s*(?:\\.|\\(|::)', statements),
                                      f'{path}: unexpected legacy dependency {name}')

    def test_native_jni_new_namespace_symbols(self):
        cpp = (ROOT / 'onda-flac-native' / 'src' / 'main' / 'cpp')
        for symbol in ('OndaFlacNativeBridge_version','OndaFlacNativeBridge_decode'):
            self.assertIn('Java_com_interbus_ondaplayer_audio_engine_' + symbol,
                          (cpp / 'onda_flac_jni.cpp').read_text())
        for symbol in ('create', 'decode', 'sampleIndex', 'release'):
            self.assertIn('Java_com_interbus_ondaplayer_audio_engine_OndaFlacFrameNative_' + symbol,
                          (cpp / 'onda_flac_frames.cpp').read_text())

if __name__ == '__main__':
    unittest.main()
