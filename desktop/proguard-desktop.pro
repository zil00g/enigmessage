# Se reduce y optimiza, pero sin ofuscar: el código es libre (GPL-3.0) y se publica con cada versión
-keepattributes SourceFile,LineNumberTable

-keep class com.enigmessage.desktop.PrincipalKt { public static void main(java.lang.String[]); }

# JNA y lazysodium cargan clases y métodos nativos por nombre
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep interface com.enigmessage.desktop.Escudo$User32 { *; }
-keep class com.goterl.lazysodium.** { *; }
-keep class com.goterl.resourceloader.** { *; }

# Driver JDBC de SQLite (se registra y carga sus nativos por reflexión)
-keep class org.sqlite.** { *; }

# Tor
-keep class net.freehaven.tor.control.** { *; }

# kotlinx.serialization
-keepclassmembers @kotlinx.serialization.Serializable class com.enigmessage.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.enigmessage.net.Paquete$* { *; }

-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn org.sqlite.**
-dontwarn kotlinx.coroutines.debug.**

# ZXing (QR): sus enums se usan como claves de EnumMap; si el optimizador los convierte en
# clases normales, la ventana de añadir contacto se cierra al dibujar el código
-keep class com.google.zxing.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
