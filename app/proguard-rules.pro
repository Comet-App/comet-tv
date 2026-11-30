# Comet TV release rules. Most libraries (Retrofit, OkHttp, kotlinx.serialization, Media3, Coil,
# androidx) ship their own consumer rules; these cover what's specific to this app.

# Retrofit builds TvApi from its annotations and generic signatures at runtime.
-keep interface tv.aniwaves.app.data.TvApi { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# Wire models are (de)serialized by kotlinx.serialization; keep their generated serializers and
# field names stable so JSON keys and the SQLite card snapshots keep working.
-keep,includedescriptorclasses class tv.aniwaves.app.data.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class tv.aniwaves.app.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
    <fields>;
}
-keepclasseswithmembers class tv.aniwaves.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Jsoup optionally uses re2j, which the app doesn't include.
-dontwarn com.google.re2j.**

# Readable crash reports without shipping names: keep line numbers, hide source file names.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
