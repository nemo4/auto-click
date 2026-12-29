// AGP 9부터 Kotlin 지원이 내장되어 있다. 컴파일러 버전을 플러그인과 맞추려고 KGP를 직접 지정한다.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
