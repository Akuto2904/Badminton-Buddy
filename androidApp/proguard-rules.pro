# R8 rules for the release build (isMinifyEnabled + isShrinkResources).
# Most libraries ship their own consumer rules (Compose, AndroidX, WorkManager, kotlinx.coroutines,
# kotlinx.serialization core). The rules below cover what those don't.

# Readable crash stack traces in Play Console (upload the mapping.txt that R8 writes with each bundle).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- kotlinx.serialization ---------------------------------------------------------------------
# Backup snapshots, the encrypted clip index and YouTube API responses are @Serializable. Ktor's
# body<T>() looks serializers up from the type at runtime, so keep the generated serializer() lookups.
-keepattributes *Annotation*, InnerClasses, RuntimeVisibleAnnotations, AnnotationDefault
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class com.example.badmintonbuddy.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.badmintonbuddy.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.badmintonbuddy.**$$serializer { *; }
-keepclassmembers class com.example.badmintonbuddy.** {
    *** Companion;
}

# --- Ktor ---------------------------------------------------------------------------------------
# YouTubeApiClient builds HttpClient { } without naming an engine, so Ktor finds the Android engine
# through ServiceLoader (META-INF/services). Keep the container R8 would otherwise remove or rename.
-keep class io.ktor.client.engine.android.AndroidEngineContainer { *; }
-keepnames class io.ktor.client.engine.HttpClientEngineContainer
-keep class * implements io.ktor.client.engine.HttpClientEngineContainer { <init>(); }
# Optional JVM-only integrations Ktor references but Android doesn't have.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.ktor.util.debug.**

# --- SQLDelight ---------------------------------------------------------------------------------
# Generated queries and the Android driver use no reflection; keep the generated schema class so
# schema/migration crashes stay readable and nothing is merged away between versions.
-keep class com.example.badmintonbuddy.db.** { *; }
-dontwarn app.cash.sqldelight.**

# --- WorkManager (Room) -------------------------------------------------------------------------
# WorkManager opens its own Room database at startup by calling WorkDatabase_Impl's no-argument
# constructor through reflection. Room 2.6.1's bundled rule keeps the class but not the constructor, and
# AGP 9's R8 no longer keeps it implicitly, so without this the release app crashes on every launch
# (NoSuchMethodException: androidx.work.impl.WorkDatabase_Impl.<init>).
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# --- Debug logging ------------------------------------------------------------------------------
# Strip verbose, debug and info logs from release builds. Warnings and errors stay (they contain no
# personal data) so field problems can still be diagnosed with logcat.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static boolean isLoggable(java.lang.String, int);
}
