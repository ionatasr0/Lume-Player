# JNI looks up these exact names/signatures in the Labs app.
-keep class com.interbus.ondaplayer.OndaFlacNativeBridge { *; }
-keep interface com.interbus.ondaplayer.OndaFlacNativeCallbacks { *; }
-keepclassmembers class * implements com.interbus.ondaplayer.OndaFlacNativeCallbacks { *; }

-keep class com.interbus.ondaplayer.OndaFlacFrameNative { *; }
# Independent Kotlin runtime names: JNI method lookup requires exact names.
-keep class com.interbus.ondaplayer.audio.engine.OndaFlacNativeBridge { *; }
-keep interface com.interbus.ondaplayer.audio.engine.OndaFlacNativeCallbacks { *; }
-keepclassmembers class * implements com.interbus.ondaplayer.audio.engine.OndaFlacNativeCallbacks { *; }
-keep class com.interbus.ondaplayer.audio.engine.OndaFlacFrameNative { *; }
