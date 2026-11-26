# Keep WhatsApp sticker content provider
-keep class com.waeasysticker.app.whatsapp.StickerContentProvider { *; }

# Keep kotlinx.serialization runtime & metadata under R8
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
