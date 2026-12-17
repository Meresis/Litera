# Litera R8 rules — Progressive dead-code shrinking without obfuscation (Play Protect & Backup safe)
-dontobfuscate
-dontoptimize

-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault, *Annotation*

# Preserve all domain models & enums (JSON / CSV / ZIP / Drive / DataStore backups)
-keep class com.litera.app.domain.model.** { *; }

# Preserve all backup payloads, bundles & serializers
-keep class com.litera.app.data.backup.** { *; }

# Preserve all Room entities, FTS entities, DAOs, database & DataStore TypeTokens
-keep class com.litera.app.data.local.** { *; }

# Preserve all remote API interfaces, Retrofit models, Kindle & ABS DTOs
-keep class com.litera.app.data.remote.** { *; }

# Preserve GitHub release DTOs & Backup/Health models in domain.util
-keep class com.litera.app.domain.util.** { *; }

# Preserve Gson TypeToken subclasses and SerializedName fields
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Suppress harmless missing optional classes in OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
