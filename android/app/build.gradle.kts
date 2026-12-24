import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val versionCodeProp = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 100
val versionNameProp = (project.findProperty("appVersionName") as String?) ?: "1.0.0"
val buildNumberProp = (project.findProperty("appBuildNumber") as String?)?.toIntOrNull() ?: 0

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "io.github.xdrive"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.xdrive"
        minSdk = 24
        targetSdk = 35
        versionCode = versionCodeProp
        versionName = versionNameProp

        buildConfigField("int", "BUILD_NUMBER", buildNumberProp.toString())
        buildConfigField("String", "REL_API", "\"https://api.github.com/repos/rf-family/drive-gabungan/releases/latest\"")
        buildConfigField("String", "OAUTH_REDIRECT_WEB", "\"https://rf-family.github.io/drive-gabungan/oauth-callback.html\"")
        buildConfigField("String", "OAUTH_REDIRECT_SCHEME", "\"io.github.xdrive://oauth\"")
        buildConfigField("String", "GOOGLE_SCOPE", "\"https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/userinfo.email\"")
    }

    signingConfigs {
        val ksPath = System.getenv("KEYSTORE_PATH") ?: keystoreProps.getProperty("storeFile")
        val ksPass = System.getenv("KEYSTORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
        val kAlias = System.getenv("KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
        val kPass = System.getenv("KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
        if (!ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && !kAlias.isNullOrBlank() && !kPass.isNullOrBlank()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.browser:browser:1.8.0")

    // Media3 / ExoPlayer
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")

    // Networking & Async
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
