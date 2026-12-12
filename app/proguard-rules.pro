# Lumora — release rules (minification disabled by default)
-keep class com.serena.lumora.data.config.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
