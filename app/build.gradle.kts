import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val localBuildProperties = Properties().also { properties ->
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(properties::load)
}
val traktRedirectUri = providers.gradleProperty("traktRedirectUri")
    .orElse(localBuildProperties.getProperty("traktRedirectUri") ?: "https://thepsychof.github.io/Esper/doc/")
    .get()
val traktRedirect = runCatching { URI(traktRedirectUri) }
    .getOrNull()
    ?.takeIf {
        it.scheme.equals("https", ignoreCase = true) &&
            !it.host.isNullOrBlank() &&
            !it.rawPath.isNullOrBlank() &&
            it.rawQuery == null &&
            it.rawFragment == null &&
            it.rawUserInfo == null
    }
val escapedTraktRedirectUri = traktRedirectUri.replace("\\", "\\\\").replace("\"", "\\\"")
val tmdbApiKey = providers.environmentVariable("TMDB_API_KEY")
    .orElse(providers.gradleProperty("tmdbApiKey"))
    .orElse(localBuildProperties.getProperty("tmdbApiKey") ?: "")
    .orElse("")
    .get()
val escapedTmdbApiKey = tmdbApiKey.replace("\\", "\\\\").replace("\"", "\\\"")
val releaseKeystoreFile = providers.environmentVariable("KEYSTORE_FILE").orNull
val releaseKeystorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
val releaseTag = providers.environmentVariable("GITHUB_REF_NAME").orNull
val taggedVersion = if (releaseTag?.startsWith("v") == true) {
    val match = Regex(
        """^v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$""",
    )
        .matchEntire(releaseTag)
        ?: throw GradleException("Release tags must use the vMAJOR.MINOR.PATCH format.")
    val versionParts = (1..3).map {
        match.groupValues[it].toIntOrNull()
            ?: throw GradleException("Release version components must fit in an integer.")
    }
    if (versionParts.any { it > 999 }) {
        throw GradleException("Release version components must be between 0 and 999.")
    }
    val baseVersionCode = versionParts[0] * 1_000_000 + versionParts[1] * 1_000 + versionParts[2]
    val versionCode = baseVersionCode * 2 - if (match.groupValues[4].isEmpty()) 0 else 1
    if (versionCode <= 0) throw GradleException("Release version codes must be positive.")
    Pair(
        "${versionParts[0]}.${versionParts[1]}.${versionParts[2]}" +
            match.groupValues[4].takeIf(String::isNotEmpty)?.let { "-$it" }.orEmpty(),
        versionCode,
    )
} else {
    "0.1.0" to 1
}

android {
    namespace = "com.thepsychof.esper"
    compileSdk {
    version = release(37) {
        minorApiLevel = 1
    }
}

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    defaultConfig {
        applicationId = "com.thepsychof.esper"
        minSdk = 26
        targetSdk = 36
        versionCode = taggedVersion.second
        versionName = taggedVersion.first

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "TMDB_API_KEY", "\"$escapedTmdbApiKey\"")
        // Public OAuth client ID: Trakt uses PKCE for mobile authorization; no client_secret exists.
        buildConfigField("String", "TRAKT_CLIENT_ID", "\"3izEJIyg67Wk9fDOBmZSJKv7N4MdDg2G9mRPck_rbVw\"")
        buildConfigField("String", "TRAKT_REDIRECT_URI", "\"$escapedTraktRedirectUri\"")
        manifestPlaceholders["traktRedirectHost"] = traktRedirect?.host ?: "missing-trakt-callback.invalid"
        manifestPlaceholders["traktRedirectPath"] = traktRedirect?.rawPath?.takeIf(String::isNotBlank)
            ?: "/trakt/callback"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "META-INF/{LICENSE,NOTICE}*"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("release") {
            if (
                !releaseKeystoreFile.isNullOrBlank() &&
                !releaseKeystorePassword.isNullOrBlank() &&
                !releaseKeyAlias.isNullOrBlank() &&
                !releaseKeyPassword.isNullOrBlank()
            ) {
                storeFile = file(releaseKeystoreFile)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

val validateReleaseSigning = tasks.register("validateReleaseSigning") {
    doLast {
        check(
            !releaseKeystoreFile.isNullOrBlank() &&
                !releaseKeystorePassword.isNullOrBlank() &&
                !releaseKeyAlias.isNullOrBlank() &&
                !releaseKeyPassword.isNullOrBlank(),
        ) {
            "Release signing requires KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD."
        }
        check(file(requireNotNull(releaseKeystoreFile)).isFile) {
            "The release keystore configured by KEYSTORE_FILE does not exist."
        }
    }
}

tasks.configureEach {
    if (name.endsWith("Release")) {
        dependsOn(validateReleaseSigning)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.media3.exoplayer)
    implementation("androidx.media3:media3-ui:${libs.androidx.media3.exoplayer.get().versionConstraint.requiredVersion}")
    implementation("io.github.anilbeesetti:nextlib-media3ext:${libs.versions.media3.get()}-0.19.0")
    implementation("androidx.media3:media3-exoplayer-hls:${libs.versions.media3.get()}")
    implementation("androidx.media3:media3-exoplayer-dash:${libs.versions.media3.get()}")
    implementation("com.hierynomus:smbj:0.15.0")
    implementation("com.emc.ecs:nfs-client:1.1.0")
    implementation("com.github.mwiede:jsch:2.28.9")
    implementation("commons-net:commons-net:3.13.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.core)

    testImplementation(libs.junit)
    testImplementation(libs.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
