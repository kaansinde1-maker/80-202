plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.pareto.timetracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pareto.timetracker"
        minSdk = 26
        targetSdk = 35
        // CI'da her derleme artan bir sürüm kodu alır (GitHub Actions çalışma numarası); yerelde 1.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.$versionCode"
    }

    // SABİT imza anahtarı: GitHub her çalışmada yeni bir "debug" anahtarı üretir ve her derleme farklı imzalanır;
    // Android farklı imzalı APK'yı mevcut uygulamanın üstüne kurmaz (silmek = veri kaybı). Repoya konan bu anahtar
    // sayesinde her sürüm bir öncekinin üstüne, verileri koruyarak kurulur. Kişisel kullanım içindir (repoyu gizli tut).
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // Debug derlemesi Compose'ta belirgin biçimde yavaştır (R8 ve baseline profile yok).
            // Release derlemesi kişisel kullanım için debug anahtarıyla imzalanır; böylece doğrudan kurulabilir.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    lint {
        // assembleRelease sırasında çalışan lint-vital derlemeyi gereksiz yere durdurmasın.
        checkReleaseBuilds = false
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
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
}
