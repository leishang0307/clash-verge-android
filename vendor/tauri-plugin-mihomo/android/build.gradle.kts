// 上游 tauri-plugin-mihomo 的 android/ 目录是空的（插件没有任何 mobile 入口，纯 Rust 命令），
// 但 Tauri 生成的安卓工程把它当成一个 library 子工程引用，没有模块就没有 variant。
// 这里补一个只有构建脚本的空模块。
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.tauri.mihomo"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_1_8
    }
}

dependencies {
    implementation(project(":tauri-android"))
}
