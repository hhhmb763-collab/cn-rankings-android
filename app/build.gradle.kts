plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val envKeystoreFile = providers.environmentVariable("KEYSTORE_FILE").orNull
val envStorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
val envKeyAlias = providers.environmentVariable("KEY_ALIAS").orNull
val envKeyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
val hasSigning = !envKeystoreFile.isNullOrBlank() && !envStorePassword.isNullOrBlank() &&
    !envKeyAlias.isNullOrBlank() && !envKeyPassword.isNullOrBlank()

android {
    namespace = "io.github.hhhmb763collab.cnrankings"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "io.github.hhhmb763collab.cnrankings"
        minSdk = 31
        targetSdk = 37
        versionCode = 4
        versionName = "0.2.1"
    }
    buildFeatures {
        compose = true
    }
    val releaseSigningConfig = if (hasSigning) {
        val ksFile = rootProject.file(envKeystoreFile!!)
        require(ksFile.isFile) { "签名密钥文件不存在: " + ksFile.absolutePath }
        signingConfigs.create("releaseSigning") {
            storeFile = ksFile
            storePassword = envStorePassword
            keyAlias = envKeyAlias
            keyPassword = envKeyPassword
        }
    } else {
        null
    }
    buildTypes {
        release {
            optimization {
                enable = true
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseSigningConfig != null) {
                signingConfig = releaseSigningConfig
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.coui)
    implementation(libs.coui.icons)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.animation.core)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
}
