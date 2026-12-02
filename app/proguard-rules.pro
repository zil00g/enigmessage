# Se reduce y optimiza, pero los nombres se mantienen (el código es público)
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Fuera los logs en release
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# JNA / lazysodium usan reflexión
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class com.goterl.lazysodium.** { *; }
-dontwarn java.awt.**

# Tor
-keep class org.torproject.jni.** { *; }
-keep class net.freehaven.tor.control.** { *; }

# SQLCipher
-keep class net.zetetic.database.** { *; }

# kotlinx.serialization
-keepclassmembers @kotlinx.serialization.Serializable class com.enigmessage.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Bouncy Castle: solo usamos ML-KEM por su API directa, el resto lo puede quitar R8
-dontwarn org.bouncycastle.**

# ZXing (QR y escáner)
-keep class com.google.zxing.** { *; }
