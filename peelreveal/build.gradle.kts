import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

group = "io.github.shabanshaban"
version = "0.1.0"

android {
    namespace = "io.github.shabanshaban.peelreveal"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    resourcePrefix = "peel_"
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
