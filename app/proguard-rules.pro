# ---- Vosk (bindings nativos) ----
-keep class org.vosk.** { *; }
-keepclassmembers class org.vosk.** { *; }
-dontwarn org.vosk.**

# ---- JNA (interoperación con código nativo) ----
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-dontwarn com.sun.jna.**

# ---- JavaMail / Activation (usan reflexión intensiva) ----
-keep class javax.mail.** { *; }
-keep class com.sun.mail.** { *; }
-keep class javax.activation.** { *; }
-keep class jakarta.** { *; }
-dontwarn javax.mail.**
-dontwarn com.sun.mail.**
-dontwarn javax.activation.**
-dontwarn jakarta.**

# ---- Kotlin metadata / coroutines ----
-keep class kotlin.Metadata { *; }

# ---- Preservar números de línea para reportes de crash ----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
