# MVP: no custom rules yet.

# kotlinx.serialization: keep generated serializers reachable through the
# reflective serializer() lookups the runtime performs.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.supernova.launcher.** {
    *** Companion;
}
-keepclasseswithmembers class com.supernova.launcher.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.supernova.launcher.**$$serializer { *; }

# Named only by the themes' viewInflaterClass. Without it AppCompat falls back
# to its own inflater, and buttons lose Material's look.
-keep class com.supernova.launcher.ui.PressViewInflater { <init>(); }
