plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// +10: продолжение нумерации после старого репозитория (последняя там была 1.0.9).
val runNumber = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1) + 10
// Постоянный ключ подписи этого приложения: обновления ставятся поверх без потери будильников.
val keystoreFile = rootProject.file("signing/podyom.p12")

android {
    namespace = "com.podyom.alarm"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.podyom.alarm"
        minSdk = 26
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        create("release") {
            storeFile = keystoreFile
            storeType = "PKCS12"
            storePassword = "podyom-app"
            keyAlias = "podyom"
            keyPassword = "podyom-app"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
