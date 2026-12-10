# R8 / ProGuard keep rules for the single signed release APK.
# ANDROID_PLAN.md §10: NewPipeExtractor, OkHttp, kotlinx.serialization, Room
# and native ffmpeg loading. These are referenced from app/build.gradle.kts
# (release buildType). AGP 8.11 fails a build when the declared file is absent.

# Keep attributes used by reflection, serialization and stack traces.
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

# ---------------------------------------------------------------------------
# NewPipeExtractor (GPLv3) — service discovery and extractor instances are
# resolved reflectively, so never rename or strip extractor classes/members.
# ---------------------------------------------------------------------------
-keep class org.schabi.newpipe.extractor.** { *; }
-keepnames class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**

# ---------------------------------------------------------------------------
# OkHttp / Okio — platform detection is reflective; the rest is shrinkable.
# ---------------------------------------------------------------------------
-keep class okhttp3.internal.platform.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# ---------------------------------------------------------------------------
# kotlinx.serialization — generated serializers and companion KSerializers.
# ---------------------------------------------------------------------------
-keepclasseswithmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.saaaveit.app.**$$serializer { *; }
-keepclassmembers class io.saaaveit.app.** {
    *** Companion;
}

# ---------------------------------------------------------------------------
# Room — database, entities and DAOs are instantiated/constructed reflectively.
# ---------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * {
    @androidx.room.PrimaryKey <fields>;
}
-dontwarn androidx.room.**

# ---------------------------------------------------------------------------
# Native ffmpeg loading (LGPL, self-built). Merger and VideoProber launch the
# `ffmpeg`/`ffprobe` executables from the directory supplied by DI via
# System.getProperty("saaaveit.ffmpeg.dir") (default filesDir/ffmpeg). Keep the
# engine-side entry points, plus the generic JNI rule for any loadLibrary path.
# ---------------------------------------------------------------------------
-keep class io.saaaveit.app.engine.native.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ---------------------------------------------------------------------------
# Rhino (transitive from NewPipeExtractor, used for signature deciphering).
# Its optional JSR-223 script-engine binding and `java.beans` introspection
# bridge are JRE-only and absent on Android. The core Context/Scriptable engine
# that NewPipe actually uses is present; these paths are never reached on device.
# ---------------------------------------------------------------------------
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor
-dontwarn javax.script.**
-dontwarn org.mozilla.javascript.engine.**
