import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release-подпись: свойства ищутся в DIARYPHONE_KEYSTORE_PROPERTIES, затем
// ../backups/diaryphone-release.properties (вне репозитория), затем keystore.properties.
val releaseKeystorePropsFile: File? = listOfNotNull(
    System.getenv("DIARYPHONE_KEYSTORE_PROPERTIES")?.let { file(it) },
    rootProject.file("../backups/diaryphone-release.properties"),
    rootProject.file("keystore.properties")
).firstOrNull { it.isFile }

val releaseKeystoreProps = Properties().apply {
    releaseKeystorePropsFile?.inputStream()?.use { load(it) }
}

val releaseStoreFile: File? = releaseKeystoreProps.getProperty("storeFile")?.let { path ->
    val f = File(path)
    if (f.isAbsolute) f else File(releaseKeystorePropsFile!!.parentFile, path)
}

android {
    namespace = "ru.absol.diaryphone"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.absol.diaryphone"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.16"
    }

    buildFeatures {
        compose = true
    }

    lint {
        // Отключаем детектор, который падает на связке Kotlin 2.1 + AGP 8.7.
        disable += "NullSafeMutableLiveData"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseKeystoreProps.getProperty("storePassword")
                keyAlias = releaseKeystoreProps.getProperty("keyAlias")
                keyPassword = releaseKeystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Свой release-ключ (CN=DiaryPhone), а не публичный debug-ключ:
            // без application-debuggable и без подписи CN=Android Debug.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
