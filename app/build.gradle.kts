import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
    alias(libs.plugins.baselineprofile)
}

// Release signing: keystore.properties in local/ (the gitignored folder for
// everything kept out of the repo; the project root also works) with
// storeFile, storePassword, keyAlias and keyPassword. This key signs local
// release APKs and Play uploads. Play signs the APKs it distributes.
// Without the file, release builds come out unsigned.
val keystoreProperties = Properties().apply {
    listOf("local/keystore.properties", "keystore.properties")
        .map(rootProject::file)
        .firstOrNull { it.exists() }
        ?.inputStream()?.use(::load)
}

android {
    namespace = "com.supernova.launcher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.supernova.launcher"
        minSdk = 28
        targetSdk = 36
        versionCode = 37
        versionName = "v0.3.7"
        // For app/src/androidTest (SmokeTest): read its warning before
        // running it on a phone in use.
        testInstrumentationRunner = "com.supernova.launcher.LauncherTestRunner"
    }

    flavorDimensions += "connectivity"
    productFlavors {
        create("offline") { dimension = "connectivity" }
        create("online") { dimension = "connectivity" }
    }

    signingConfigs {
        if (!keystoreProperties.isEmpty) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // A separate app beside the release one, so the dev build and the
        // APK testers get can sit on one phone. The namespace (and so every
        // class name and the settings alias) stays com.supernova.launcher.
        debug {
            applicationIdSuffix = ".debug"
            // English (XA) and Arabic (XB): made-up languages that show text
            // left out of the translations, and text cut off once longer.
            isPseudoLocalesEnabled = true
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        viewBinding = true
    }

    // The app's language can be picked in Android's settings (13 and later),
    // from the languages in res. A new values-xx folder is all it takes; the
    // language of res/values is named in res/resources.properties.
    androidResources {
        generateLocaleConfig = true
    }

    // Settings > Language (AppLanguage) can switch to any language the app
    // ships, so a Play bundle must keep them all in every install rather
    // than only the phone's.
    bundle {
        language {
            enableSplit = false
        }
    }

    // No Google-encrypted dependency report in the APK signing block: F-Droid's
    // scanner rejects it, and it breaks reproducible-build verification.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Ship DataStore's prebuilt native library exactly as it comes in the AAR.
    // AGP strips it only where an NDK is installed, so without this a build on
    // a dev machine differs from F-Droid's NDK-less build and the reproducible
    // build check fails.
    packaging {
        jniLibs {
            keepDebugSymbols += "**/libdatastore_shared_counter.so"
        }
    }

    lint {
        // Everything lint found on 2026-09-24 is parked in the baseline; anything
        // new fails the build. Regenerate by deleting the file and running lintOfflineDebug.
        baseline = file("lint-baseline.xml")
        warningsAsErrors = true
        abortOnError = true
        // "A newer version is available" isn't a defect in this code, and with
        // warningsAsErrors every upstream release would break the build.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
        // Text not translated yet shows in English, so new text can land
        // before its translations (TRANSLATING.md). What breaks a translation
        // (one whose English is gone, a wrong placeholder) still fails.
        disable += "MissingTranslation"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // AGP 9's built-in Kotlin: the compiler is the plugin's own, and its
    // options live under android {} rather than in a kotlin {} block.
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

}

// Keep one generated startup and baseline profile for both flavors.
baselineProfile {
    mergeIntoMain = true
}

// Settings > About > What's new shows the release notes the store listing
// carries, so they ship in the app as assets (<versionCode>.txt each).
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addStaticSourceDirectory(
            rootProject.file("fastlane/metadata/android/en-US/changelogs").path
        )
    }
}

// Gradle uninstalls the app after connected tests, which wipes a launcher's
// home screen. They run only on CI's throwaway emulator, which passes
// supernovaDisposable; on a phone, install both APKs and use `am instrument`.
val disposableDevice = providers
    .gradleProperty("android.testInstrumentationRunnerArguments.supernovaDisposable")
    .orNull == "true"
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    doFirst {
        if (!disposableDevice) {
            throw GradleException(
                "Connected tests uninstall the app afterwards. On a phone, install the APKs and run " +
                    "am instrument; on a throwaway emulator pass " +
                    "-Pandroid.testInstrumentationRunnerArguments.supernovaDisposable=true"
            )
        }
    }
}

// Unit tests bring detekt along, so a change that passes its tests can't
// skip the static checks CI runs.
tasks.matching { it.name.startsWith("test") && it.name.endsWith("DebugUnitTest") }
    .configureEach { finalizedBy("detekt") }

// Release APKs carry the git revision, which AGP can't read in a git worktree
// (.git is a file there): the APK then differs from F-Droid's build of the tag.
val inGitWorktree = rootProject.file(".git").isFile
tasks.matching {
    it.name.startsWith("package") && (it.name.endsWith("Release") || it.name.endsWith("ReleaseBundle"))
}.configureEach {
    doFirst {
        if (inGitWorktree) throw GradleException("Build release APKs from a normal clone, not a git worktree")
    }
}

detekt {
    // Static analysis alongside lint: the default rule set, with everything it
    // found on 2026-09-24 parked in the baseline so only new findings fail.
    // Refresh with :app:detektBaseline.
    buildUponDefaultConfig = true
    baseline = file("detekt-baseline.xml")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.recyclerview)
    implementation(libs.viewpager2)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.coordinatorlayout)
    implementation(libs.androidx.gridlayout)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)

    // Installs the baseline profile on devices that take one (API 28+), so a
    // fresh install runs pre-compiled code for the start-up path the
    // :baselineprofile module recorded.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Debug builds only: watches for leaked activities, views and view models.
    debugImplementation(libs.leakcanary)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlin.reflect)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
