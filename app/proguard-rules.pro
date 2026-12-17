# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserva nomes de atributos para rastreamento de erros e reflection segura
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepclassmembers class * {
    @kotlin.Metadata <fields>;
}

# Moshi codegen + Kotlin reflection fallback
-keepclasseswithmembers class * {
    @com.squareup.moshi.JsonClass *;
}
-keepclassmembers class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keep class com.example.data.remote.* { *; }

# Retrofit service interfaces e retornos suspend/Call
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Room entities, DAOs e Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Media3 / ExoPlayer / Service
-keep class com.example.player.PodcastPlaybackService { *; }
-keep class com.example.OndaCastApplication { *; }

