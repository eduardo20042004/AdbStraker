import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.revivelink.host"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.revivelink.host"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.3.0"

        // Endpoint do AdbStraker Relay (mesmo arquivo gitignored do app)
        val vpsProps = Properties()
        val vpFile = rootProject.file("vps.properties")
        if (vpFile.exists()) {
            vpsProps.load(vpFile.inputStream())
        }
        buildConfigField("String", "VPS_RELAY_URL", "\"${vpsProps.getProperty("relay_url", "")}\"")
        buildConfigField("String", "VPS_RELAY_TOKEN", "\"${vpsProps.getProperty("relay_token", "")}\"")
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
}
