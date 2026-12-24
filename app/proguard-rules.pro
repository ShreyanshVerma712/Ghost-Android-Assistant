# Keep kotlinx.serialization models for AI providers, settings, mascot appearance, and task history
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ghost.assistant.ai.**$$serializer { *; }
-keep,includedescriptorclasses class com.ghost.assistant.memory.**$$serializer { *; }
-keep,includedescriptorclasses class com.ghost.assistant.executor.**$$serializer { *; }
-keep,includedescriptorclasses class com.ghost.assistant.mascot.**$$serializer { *; }
-keep,includedescriptorclasses class com.ghost.assistant.settings.**$$serializer { *; }
-keepclassmembers class com.ghost.assistant.ai.** {
    *** Companion;
}
-keepclassmembers class com.ghost.assistant.memory.** {
    *** Companion;
}
-keepclassmembers class com.ghost.assistant.executor.** {
    *** Companion;
}
-keepclassmembers class com.ghost.assistant.mascot.** {
    *** Companion;
}
-keepclassmembers class com.ghost.assistant.settings.** {
    *** Companion;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
