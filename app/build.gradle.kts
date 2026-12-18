plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystoreFile = providers.environmentVariable("KEYSTORE_FILE").orNull
val keystorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
val keyAlias = providers.environmentVariable("KEY_ALIAS").orNull
val keyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
val hasSigning = !keystoreFile.isNullOrBlank() && !keystorePassword.isNullOrBlank() &&
    !keyAlias.isNullOrBlank() && !keyPassword.isNullOrBlank()

android {
    namespace = "io.github.hhhmb763collab.cnrankings"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "io.github.hhhmb763collab.cnrankings"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }
    buildFeatures {
        compose = true
    }
    val releaseSigningConfig = if (hasSigning) {
        val ksFile = rootProject.file(keystoreFile!!)
        println("SIGNING_DIAG hasSigning=true keystoreFile=" + ksFile.absolutePath + " exists=" + ksFile.isFile)
        require(ksFile.isFile) { "签名密钥文件不存在: " + ksFile.absolutePath }
        signingConfigs.create("releaseSigning") {
            storeFile = ksFile
            storePassword = keystorePassword
            keyAlias = keyAlias
            keyPassword = keyPassword
            storeType = "PKCS12"
        }.also {
            println("SIGNING_DIAG cfg.storeFile=" + it.storeFile + " alias=" + it.keyAlias)
        }
    } else {
        println("SIGNING_DIAG hasSigning=false")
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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
}
