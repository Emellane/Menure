# Keep kotlinx.serialization, Retrofit DTOs, and Compose Navigation type-safe routes
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.menure.app.data.remote.dto.**$$serializer { *; }
-keepclassmembers class com.menure.app.data.remote.dto.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.menure.app.data.remote.lyrics.**$$serializer { *; }
-keepclassmembers class com.menure.app.data.remote.lyrics.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }

-keep,includedescriptorclasses class com.menure.app.player.**$$serializer { *; }
-keepclassmembers class com.menure.app.player.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }

# Keep @Serializable Navigation Compose routes intact under R8
-keep @kotlinx.serialization.Serializable class com.menure.app.ui.navigation.** { *; }
-keep,includedescriptorclasses class com.menure.app.ui.navigation.**$$serializer { *; }
-keepclassmembers class com.menure.app.ui.navigation.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }

# Keep CastOptionsProvider instantiated via reflection by Google Cast SDK
-keep class com.menure.app.player.CastOptionsProvider { *; }

# Keep Hilt WorkManager workers
-keep class com.menure.app.worker.** { *; }
