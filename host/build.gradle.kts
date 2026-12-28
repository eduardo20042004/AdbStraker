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
        versionCode = 6
        versionName = "1.5.0"

        // Endpoint do AdbStraker Relay (mesmo arquivo gitignored do app)
        val vpsProps = Properties()
        val vpFile = rootProject.file("vps.properties")
        if (vpFile.exists()) {
            vpsProps.load(vpFile.inputStream())
        }
        buildConfigField("String", "VPS_RELAY_URL", "\"${vpsProps.getProperty("relay_url", "")}\"")
        buildConfigField("String", "VPS_RELAY_TOKEN", "\"${vpsProps.getProperty("relay_token", "")}\"")
        buildConfigField("String", "VPS_RELAY_PUBKEY", "\"${vpsProps.getProperty("relay_pubkey", "")}\"")
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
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
                signingConfigs.getByName("debugConfig")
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
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                // Maven Central 429 na rede do sandbox: runtime do Robolectric via espelho
                test.systemProperty("robolectric.dependency.repo.url", "https://maven.aliyun.com/repository/public")
                test.systemProperty("robolectric.dependency.repo.id", "aliyun")
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")
}
