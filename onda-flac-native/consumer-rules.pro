# JNI looks up these exact names/signatures in the Labs app.
-keep class com.interbus.ondaplayer.OndaFlacNativeBridge { *; }
-keep interface com.interbus.ondaplayer.OndaFlacNativeCallbacks { *; }
-keepclassmembers class * implements com.interbus.ondaplayer.OndaFlacNativeCallbacks { *; }

-keep class com.interbus.ondaplayer.OndaFlacFrameNative { *; }
