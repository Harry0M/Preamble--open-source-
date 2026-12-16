# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# ── Keep line numbers for crash reports ──
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ── Room DAO & Entity ──
-keep class com.theblankstate.preamble.data.Task { *; }
-keep class com.theblankstate.preamble.data.DateStats { *; }

# ── Firestore serialization for sync DTOs ──
-keep class com.theblankstate.preamble.sync.RemoteTask { *; }
-keepclassmembers class com.theblankstate.preamble.sync.RemoteTask {
    public <init>();
    public <init>(...);
}

# ── Gson reflection ──
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# ── OkHttp ──
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }

# ── Google API Client ──
-keep class com.google.api.client.** { *; }
-keep class com.google.api.services.** { *; }
-dontwarn com.google.api.client.googleapis.extensions.android.**
-dontwarn com.google.api.client.http.**

# ── Google Play Services Auth ──
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.** { *; }

# ── Kotlin coroutines ──
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# ── Compose: keep @Composable functions referenced by reflection ──
-keep class kotlin.Metadata { *; }

# ── PostHog Analytics SDK ──
-keep class com.posthog.** { *; }
-dontwarn com.posthog.**

# ---------------------------------------------------------------------------
# Reflectively-instantiated models (Firestore toObject, Gson fromJson)
# ---------------------------------------------------------------------------
# Safety net for the whole app package: preserve the no-argument constructor
# wherever one exists. Firestore and Gson both need it, and a Kotlin data class
# with all-default parameters has one that no code ever calls — so R8 happily
# removes it and the failure only appears in a minified build as
# "Class X does not define a no-argument constructor".
#
# This keeps ONLY the constructor, so classes and other members still shrink
# and obfuscate normally. Model classes additionally carry @Keep (see
# WorkspaceRepository) which preserves their property names, since Firestore
# matches document fields to property names.
-keepclassmembers class com.theblankstate.preamble.** {
    <init>();
}

# ---------------------------------------------------------------------------
# Gson-deserialized models
# ---------------------------------------------------------------------------
# These are parsed reflectively by field name (Gson().fromJson), and the
# release build has isMinifyEnabled = true. Without these keeps R8 renames the
# fields, Gson finds nothing to bind, and every assistant message that carries
# render blocks silently renders blank — a bug that only ever shows up in a
# release build, never in debug.
-keep class com.theblankstate.preamble.ui.screens.AiRenderEnvelope { *; }
-keep class com.theblankstate.preamble.ui.screens.AiRenderBlock { *; }
-keep class com.theblankstate.preamble.ui.screens.AiRenderGroup { *; }
-keep class com.theblankstate.preamble.ui.screens.AiRenderItem { *; }

# Catch-all for any future Gson model: keep field names on anything that is
# only ever constructed by deserialization.
-keepclassmembers class com.theblankstate.preamble.** {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ---------------------------------------------------------------------------
# Billing
# ---------------------------------------------------------------------------
# RevenueCat ships consumer rules; this only silences reflection warnings.
-dontwarn com.revenuecat.purchases.**
-keep class com.revenuecat.purchases.** { *; }
