# Onda Player — isolated Kotlin audio runtime

## Modules
- `onda-audio-api`: Kotlin interface and StateFlow contract; **no Android UI or legacy implementation**.
- `onda-audio-engine`: standalone Media3/ExoPlayer owner with native libFLAC renderer, AudioTrack buffer policy, JNI decoder, local URI queue and optional MediaSessionService.
- `onda-flac-native`: preserved C++ libFLAC/NDK implementation with additive JNI entry points for the new Kotlin namespace.

The existing `app` is unchanged in behavior. Only its **Labs flavor** now declares the runtime dependency. The original playback and settings continue to coexist until migration. The native module retains old JNI symbols.

## How the NEW UI connects
Prefer the public `OndaAudioEngine` contract. For an in-process prototype:
```kotlin
val engine: OndaAudioEngine = OndaAudioEngineRuntime.create(context) // call on main thread
// Pass already-granted local URIs, never legacy file IDs:
engine.load(listOf(AudioTrackRef("1", "content://media/external/audio/media/123")))
engine.play()
// Call engine.release() exactly once when the owner is destroyed.
```
The runtime internally owns **one ExoPlayer** and exposes `media3Player` only for session integration. Playback state is a StateFlow. No `MainActivity`, WebView, library engine, playlist system, JSON bridge, AudioLab or old settings are referenced.

## Background playback
The optional `OndaEngineMediaSessionService` is included but **intentionally not registered in the old app manifest**. When the replacement app is ready, register it as a foreground mediaPlayback MediaSessionService, remove/disable the old `PlaybackService`, and use Media3 `MediaController` from the UI. Do not instantiate both owners simultaneously.

## Compatibility
- Native libFLAC 16-bit PCM uses PCM16 AudioTrack; 24-bit integer input is represented exactly as float32 (no 16-bit intermediate).
- AudioLab DSP is intentionally **not included**. This engine is a faithful PCM path; effects will be redesigned separately.
- FLAC is not silently handed to MediaCodec if native decode/float output is unsupported.
- Standard flavor continues to use original playback. Labs can adopt the new runtime explicitly.
- Audio URIs must be `content://` or `file://`; callers are responsible for URI permissions.
- The media library, persistent queue, error recovery, cross-track state and new UI remain distinct future work.

## Verification required
1. Run `./gradlew :onda-audio-engine:testDebugUnitTest :onda-audio-engine:assembleDebug`.
2. Run `./gradlew :app:assembleLabsDebug :app:assembleStandardDebug`.
3. On device, verify local FLAC 16/24-bit, pause, seek, transitions, notification session, format switching, speed, foreground lifetime and audio focus.
4. After these gates, delete legacy app code/assets in a separate audited commit.

This commit establishes a full implementation boundary, **not a certified APK**. No compilation or hardware tests were executed by this connector session.
