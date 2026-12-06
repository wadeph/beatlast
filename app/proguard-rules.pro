# IronLog keeps all model classes via Room and kotlinx.serialization; keep them intact.
-keep class com.ironlog.app.data.db.** { *; }
-keep class com.ironlog.app.sync.** { *; }

-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ironlog.app.**$$serializer { *; }
-keepclassmembers class com.ironlog.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.ironlog.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
