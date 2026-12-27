import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProps =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.isFile) file.inputStream().use { load(it) }
    }

val allowedPublicEnvKeys =
    setOf(
        "NEXT_PUBLIC_SUPABASE_URL",
        "NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY",
        "NEXT_PUBLIC_SUPABASE_ANON_KEY",
    )

// Reutiliza solo las claves públicas de Supabase del `.env.local` de la WebApp (nunca claves privadas).
val envLocalPublic: Map<String, String> =
    buildMap {
        val envFile = rootProject.file("../.env.local")
        if (!envFile.isFile) return@buildMap
        envFile.forEachLine(Charsets.UTF_8) { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            val sep = line.indexOf('=')
            if (sep <= 0) return@forEachLine
            val key = line.substring(0, sep).trim()
            if (key !in allowedPublicEnvKeys) return@forEachLine
            val value =
                line
                    .substring(sep + 1)
                    .trim()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
            if (value.isNotEmpty()) put(key, value)
        }
    }

fun configValue(name: String): String =
    (
        System.getenv(name)
            ?: localProps.getProperty(name)
            ?: ""
    ).trim()

val supabaseUrl =
    configValue("SUPABASE_URL")
        .ifBlank { configValue("NEXT_PUBLIC_SUPABASE_URL") }
        .ifBlank { envLocalPublic["NEXT_PUBLIC_SUPABASE_URL"].orEmpty() }

val supabasePublishableKey =
    configValue("SUPABASE_PUBLISHABLE_KEY")
        .ifBlank { configValue("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY") }
        .ifBlank { configValue("NEXT_PUBLIC_SUPABASE_ANON_KEY") }
        .ifBlank {
            envLocalPublic["NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY"]
                ?: envLocalPublic["NEXT_PUBLIC_SUPABASE_ANON_KEY"]
                ?: ""
        }

fun String.asBuildConfigString(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val appVersionName = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() } ?: "1.0.0-dev"
val appVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 10000

val releaseKeystorePath = configValue("KEYSTORE_FILE")
val releaseKeystorePassword = configValue("KEYSTORE_PASSWORD")
val releaseKeyAlias = configValue("KEY_ALIAS")
val releaseKeyPassword = configValue("KEY_PASSWORD")
val hasReleaseSigning =
    releaseKeystorePath.isNotBlank() &&
        file(releaseKeystorePath).isFile &&
        releaseKeystorePassword.isNotBlank() &&
        releaseKeyAlias.isNotBlank() &&
        releaseKeyPassword.isNotBlank()

android {
    namespace = "dev.jesusmolano.expenselog"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.jesusmolano.expenselog"
        minSdk = 31
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", supabaseUrl.asBuildConfigString())
        buildConfigField(
            "String",
            "SUPABASE_PUBLISHABLE_KEY",
            supabasePublishableKey.asBuildConfigString(),
        )
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["authScheme"] = "expenselog-debug"
        }
        release {
            manifestPlaceholders["authScheme"] = "expenselog"
            signingConfig =
                if (hasReleaseSigning) {
                    signingConfigs.getByName("release")
                } else {
                    // Solo para comprobar R8 en local; android-release.yml exige el keystore real.
                    signingConfigs.getByName("debug")
                }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.mlkit.genai.prompt)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
