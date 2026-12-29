plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 버전 번호: GitHub Actions 실행 번호를 그대로 씀 (빌드할 때마다 1씩 올라가 덮어 설치 가능)
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

// 서명 키: GitHub Actions가 비밀값(AUTOCLICK_KEYSTORE_B64)을 파일로 풀어 경로를 넘겨 줌
// 같은 키로 서명해야 휴대폰에서 지우지 않고 덮어 설치할 수 있음
val keystorePath: String? = System.getenv("AUTOCLICK_KEYSTORE")
val keystorePassword: String? = System.getenv("AUTOCLICK_KEYSTORE_PASSWORD")

android {
    namespace = "io.github.nemo4.autoclick"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.nemo4.autoclick"
        minSdk = 26
        targetSdk = 36
        versionCode = runNumber
        versionName = "1.0.$runNumber"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storeType = "pkcs12"
                storePassword = keystorePassword
                keyAlias = "autoclick"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 서명 키가 없으면(시험 빌드) 디버그 키로 서명
            signingConfig = if (keystorePath != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // 앱 안 업데이트 확인에서 지금 버전 번호(BuildConfig.VERSION_CODE)를 씀
        buildConfig = true
    }

    lint {
        // lint는 GitHub Actions의 lint 작업에서 따로 돌리므로 릴리스 빌드 때는 생략
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // 스크립트를 JSON 파일로 저장
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    // 앱 화면 (Compose)
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    // 단위 테스트: 실행 엔진, 저장
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.5.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    // 기기 테스트: 에뮬레이터에서 실제 터치와 정지
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
}
