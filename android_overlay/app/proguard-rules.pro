# O motor nativo (JNI) acha os métodos pelo nome da classe: renomear aqui deixa o app mudo.
-keep class com.interbus.ondaplayer.engine.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keepattributes SourceFile,LineNumberTable
# jaudiotagger (etiquetas): cita classes de computador que não existem no Android e carrega partes por nome.
-keep class org.jaudiotagger.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
