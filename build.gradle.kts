// 플러그인 버전은 여기서만 정함 (빌드는 GitHub Actions에서 Gradle 9.9.4 + JDK 21로 실행)
// AGP 9부터 Kotlin 지원이 내장되어 있어, 컴파일러 버전을 플러그인과 맞추려고 Kotlin 플러그인을 직접 지정함
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}
