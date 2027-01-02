import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.gms.google.services)
    alias(libs.plugins.google.firebase.crashlytics)
}

val localProperties = Properties()
rootProject.file("local.properties").let { file ->
    if (file.exists()) FileInputStream(file).use { localProperties.load(it) }
}

// AdMob. Google's published test IDs (developers.google.com/admob/android/test-ads)
// and the real IDs from local.properties, which never enter version control.
val ADMOB_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
val ADMOB_TEST_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"
val ADMOB_TEST_NATIVE_ID = "ca-app-pub-3940256099942544/2247696110"
val admobAppId = localProperties.getProperty("ADMOB_APP_ID", "").trim()
val admobBannerId = localProperties.getProperty("ADMOB_BANNER_UNIT_ID", "").trim()
val admobNativeId = localProperties.getProperty("ADMOB_NATIVE_UNIT_ID", "").trim()

// Resolved before the android block so the missing-keystore warning can fire
// at configuration time, while the build is still cheap to abandon.
val uploadKeystore = localProperties.getProperty("PREAMBLE_KEYSTORE_FILE")
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }
val hasUploadKeystore = uploadKeystore?.exists() == true

// Android Studio's "Generate Signed App Bundle / APK" wizard supplies the
// keystore through these injected properties instead of local.properties, and
// they take precedence over any signingConfig declared here. Detecting them
// keeps the warning below from crying wolf on a build that will in fact be
// signed -- a warning that fires on correct builds is one you stop reading.
val studioInjectedSigning = project.hasProperty("android.injected.signing.store.file")

// Warn only when a release task was actually requested and nothing is going to
// sign it. The one build where this matters is the one you are about to upload.
if (!hasUploadKeystore && !studioInjectedSigning &&
    gradle.startParameter.taskNames.any { it.contains("elease") }
) {
    logger.warn(
        "\n*** preamble: no upload keystore found. The release artifact will be UNSIGNED " +
        "and Play Console will reject it.\n" +
        "    Either use Android Studio > Build > Generate Signed App Bundle / APK,\n" +
        "    or add to local.properties: PREAMBLE_KEYSTORE_FILE, PREAMBLE_KEYSTORE_PASSWORD, " +
        "PREAMBLE_KEY_ALIAS, PREAMBLE_KEY_PASSWORD\n"
    )
}

android {
    namespace = "com.theblankstate.preamble"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.theblankstate.preamble"
        minSdk = 24
        targetSdk = 36
        versionCode = 18
        versionName = "1.8"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"


        // AI config from local.properties (gitignored, safe).
        // Default provider/model — can be overridden live via Firebase Remote Config.
        buildConfigField("String", "AI_PROVIDER", "\"${localProperties.getProperty("AI_PROVIDER", "MISTRAL")}\"")
        buildConfigField("String", "AI_API_KEY", "\"${localProperties.getProperty("AI_API_KEY", "")}\"")
        buildConfigField("String", "AI_MODEL", "\"${localProperties.getProperty("AI_MODEL", "")}\"")

        // Cheap-tier provider for extraction/planner/summarizer.
        buildConfigField("String", "AI_MEMORY_PROVIDER", "\"${localProperties.getProperty("AI_MEMORY_PROVIDER", "GEMINI")}\"")
        buildConfigField("String", "AI_MEMORY_API_KEY", "\"${localProperties.getProperty("AI_MEMORY_API_KEY", "")}\"")
        buildConfigField("String", "AI_MEMORY_MODEL", "\"${localProperties.getProperty("AI_MEMORY_MODEL", "")}\"")

        // Per-provider keys bundled at build time. Remote Config picks which one is active.
        // Leave a key blank if you don't have an account for that provider.
        buildConfigField("String", "AI_KEY_MISTRAL", "\"${localProperties.getProperty("AI_KEY_MISTRAL", localProperties.getProperty("AI_API_KEY", ""))}\"")
        buildConfigField("String", "AI_KEY_GEMINI", "\"${localProperties.getProperty("AI_KEY_GEMINI", localProperties.getProperty("AI_MEMORY_API_KEY", ""))}\"")
        buildConfigField("String", "AI_KEY_OPENAI", "\"${localProperties.getProperty("AI_KEY_OPENAI", "")}\"")
        buildConfigField("String", "AI_KEY_CLAUDE", "\"${localProperties.getProperty("AI_KEY_CLAUDE", "")}\"")

        // PostHog analytics
        buildConfigField("String", "POSTHOG_API_KEY", "\"${localProperties.getProperty("POSTHOG_API_KEY", "")}\"")
        buildConfigField("String", "POSTHOG_HOST", "\"${localProperties.getProperty("POSTHOG_HOST", "https://us.i.posthog.com")}\"")

        // RevenueCat public SDK key (the "goog_..." one).
        //
        // This key is public by design — it ships inside the APK and only
        // identifies the app to RevenueCat. It is read from local.properties
        // rather than hardcoded so the repo stays free of account identifiers
        // and so a key rotation does not need a source change.
        //
        // There is exactly ONE Google key per RevenueCat app; sandbox and
        // production both use it. Never put a secret key (sk_...) here.
        buildConfigField("String", "REVENUECAT_API_KEY", "\"${localProperties.getProperty("REVENUECAT_API_KEY", "")}\"")
    }

    // Upload-key signing for the release bundle.
    //
    // Credentials live in local.properties (gitignored) rather than here, so a
    // keystore password never reaches version control. Required entries:
    //   PREAMBLE_KEYSTORE_FILE=C:/Users/palha/keys/upload-keystore.jks
    //   PREAMBLE_KEYSTORE_PASSWORD=...
    //   PREAMBLE_KEY_ALIAS=...
    //   PREAMBLE_KEY_PASSWORD=...
    //
    // The config is registered only when the keystore file actually exists.
    // Declaring it unconditionally would break configuration on any clone that
    // lacks the keystore -- including CI running debug-only tasks -- because
    // Gradle validates storeFile eagerly.
    signingConfigs {
        if (hasUploadKeystore) {
            create("release") {
                storeFile = uploadKeystore
                storePassword = localProperties.getProperty("PREAMBLE_KEYSTORE_PASSWORD")
                keyAlias = localProperties.getProperty("PREAMBLE_KEY_ALIAS")
                keyPassword = localProperties.getProperty("PREAMBLE_KEY_PASSWORD")

                // Play App Signing re-signs the delivered APKs, but the upload
                // artifact itself still has to carry a v1+v2 signature.
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        // Only the e2e build type below talks to the Firebase emulators.
        debug {
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            buildConfigField("String", "E2E_TEST_EMAIL", "\"\"")
            // Debug builds always use Google's public AdMob test IDs, whatever
            // local.properties says: tapping your own live ads from a dev build
            // counts as invalid traffic and can get the AdMob account suspended.
            manifestPlaceholders["admobAppId"] = ADMOB_TEST_APP_ID
            buildConfigField("String", "ADMOB_BANNER_UNIT_ID", "\"$ADMOB_TEST_BANNER_ID\"")
            buildConfigField("String", "ADMOB_NATIVE_UNIT_ID", "\"$ADMOB_TEST_NATIVE_ID\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )

            // Without this the release artifact is unsigned and Play rejects
            // the upload. Left unset when no keystore is present so that
            // `assembleRelease` still works for R8 and manifest verification.
            if (hasUploadKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }

            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            buildConfigField("String", "E2E_TEST_EMAIL", "\"\"")

            // Real AdMob IDs come from local.properties (ADMOB_APP_ID,
            // ADMOB_BANNER_UNIT_ID, ADMOB_NATIVE_UNIT_ID). With no unit IDs the
            // release build requests no ads at all. The app ID falls back to the
            // test ID only because the SDK refuses to start without one.
            manifestPlaceholders["admobAppId"] = admobAppId.ifBlank { ADMOB_TEST_APP_ID }
            buildConfigField("String", "ADMOB_BANNER_UNIT_ID", "\"$admobBannerId\"")
            buildConfigField("String", "ADMOB_NATIVE_UNIT_ID", "\"$admobNativeId\"")
        }
        // End-to-end tests on an Android emulator against the local Firebase
        // emulators (auth, firestore, functions, storage); 10.0.2.2 is the host
        // machine as seen from the AVD. src/e2e holds a google-services.json for
        // the fake demo-preamble project and a manifest that allows cleartext
        // only to the emulator hosts. Every third-party key is blank, so
        // RevenueCat, PostHog and the bundled AI providers stay unconfigured.
        create("e2e") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "true")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"10.0.2.2\"")
            buildConfigField("String", "E2E_TEST_EMAIL", "\"e2e-alice@example.com\"")
            buildConfigField("String", "REVENUECAT_API_KEY", "\"\"")
            buildConfigField("String", "POSTHOG_API_KEY", "\"\"")
            buildConfigField("String", "AI_API_KEY", "\"\"")
            buildConfigField("String", "AI_MEMORY_API_KEY", "\"\"")
            buildConfigField("String", "AI_KEY_MISTRAL", "\"\"")
            buildConfigField("String", "AI_KEY_GEMINI", "\"\"")
            buildConfigField("String", "AI_KEY_OPENAI", "\"\"")
            buildConfigField("String", "AI_KEY_CLAUDE", "\"\"")
        }
    }
    compileOptions {
        // The planner and weekly windows use java.time on Android 7 (API 24–25).
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.all {
            // Run JVM unit tests on the JUnit Platform so jqwik properties and
            // JUnit 5 (Jupiter) tests execute. The junit-vintage-engine keeps the
            // existing JUnit 4 tests running on the same platform.
            it.useJUnitPlatform()
        }
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/INDEX.LIST",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.graphics:graphics-shapes:1.0.0-rc01")

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.functions)
    implementation(libs.firebase.config)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Google Calendar API
    implementation(libs.play.services.auth)
    implementation(libs.google.api.client.android)
    implementation(libs.google.api.services.calendar)
    implementation(libs.google.api.services.tasks)
    implementation("com.google.http-client:google-http-client-gson:2.1.0")


    // Glance (Home Screen Widget)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    ksp(libs.androidx.room.compiler)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Network (for AI providers)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // Coil for SVG loading
    implementation("io.coil-kt:coil-compose:2.5.0")
    implementation("io.coil-kt:coil-svg:2.5.0")

    // PostHog analytics
    implementation("com.posthog:posthog-android:3.7.4")

    // AdMob, for free users only: one native ad in the Home task list and one
    // banner in the task detail sheet. Premium users never load an ad.
    // 24.9.0 is the newest line whose minimum Kotlin (2.1) this project's Kotlin
    // 2.0.21 compiler can still read; 25.6.0 requires Kotlin 2.3. Adding it means
    // the Play "advertising ID" and "Ads" declarations must both be "Yes".
    implementation("com.google.android.gms:play-services-ads:24.9.0")
    // Google's certified consent platform. Required for AdMob in the EEA, the UK
    // and Switzerland; also handles US state privacy messages.
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")

    // Konfetti — confetti celebration animations
    implementation("nl.dionsegijn:konfetti-compose:2.0.5")
    // Play In-App Updates
    implementation(libs.play.app.update)
    implementation(libs.play.app.update.ktx)

    // RevenueCat Purchases SDK (In-App Subscriptions & Purchases).
    // 10.x bundles Google Play Billing Library 8.3.0. Play refuses new uploads
    // built against Billing 7.x, which is what the 8.12.2 line shipped.
    implementation("com.revenuecat.purchases:purchases:10.27.1")

    // Play In-App Reviews
    implementation(libs.play.review)
    implementation(libs.play.review.ktx)

    // Play Install Referrer — carries invite={CODE} from the browser invite page
    // through a Play install, which is the only way that code survives when the
    // app was not installed when the link was opened.
    implementation("com.android.installreferrer:installreferrer:2.2")

    constraints {
        implementation("io.grpc:grpc-api:1.62.2") {
            version { strictly("1.62.2") }
            because("Firestore runtime currently resolves grpc-core 1.62.2; grpc-api 1.70 causes NoClassDefFoundError at runtime.")
        }
        implementation("io.grpc:grpc-context:1.62.2") {
            version { strictly("1.62.2") }
            because("Keep grpc modules aligned with Firestore's grpc-core/grpc-android versions.")
        }
    }

    testImplementation(libs.junit)
    // JUnit 5 (Jupiter) + jqwik for JVM property-based and unit tests of pure logic.
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jqwik)
    // Allow the existing JUnit 4 tests to run on the JUnit Platform.
    testRuntimeOnly(libs.junit.vintage.engine)
    // JUnit Platform launcher must be on the test runtime classpath explicitly
    // (Gradle 9 no longer injects it automatically).
    testRuntimeOnly(libs.junit.platform.launcher)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    implementation(libs.androidx.profileinstaller)
}
