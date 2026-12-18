# Regras do R8 para o release do Onda Player.

# Motor Onda / Lume: as bibliotecas nativas (JNI) encontram os métodos pelo nome da classe e do
# método (Java_com_interbus_ondaplayer_engine_...). Renomear ou remover qualquer coisa aqui quebra
# a reprodução, então o pacote inteiro do motor fica como está.
-keep class com.interbus.ondaplayer.engine.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Nomes de arquivo e linha nos relatos de erro continuam úteis.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
