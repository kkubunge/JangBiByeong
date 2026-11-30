plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.kkubunge.jangbibyeong"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kkubunge.jangbibyeong"
        minSdk = 24
        targetSdk = 35

        // CI 빌드 번호를 versionCode로 주입하여 매 빌드마다 기존 데이터를 유지한 채 덮어쓰기 업데이트가 가능하게 한다.
        val ciVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        val ciVersionName = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() } ?: "1.0.0"
        val buildId = (project.findProperty("buildId") as String?)?.takeIf { it.isNotBlank() } ?: "local"

        versionCode = ciVersionCode
        versionName = ciVersionName

        buildConfigField("String", "BUILD_ID", "\"$buildId\"")
        buildConfigField("String", "GITHUB_REPO", "\"kkubunge/JangBiByeong\"")
        buildConfigField("String", "APK_ASSET_NAME", "\"JangBiByeong-debug.apk\"")
    }

    signingConfigs {
        getByName("debug") {
            val fixedKeystore = rootProject.file("app/debug.keystore")
            if (fixedKeystore.exists()) {
                storeFile = fixedKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            // 패키지명을 고정하여 항상 동일 앱 업데이트로 처리되도록 유지한다.
            isMinifyEnabled = false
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
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    debugImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    debugImplementation("androidx.compose.ui:ui-tooling")
}
