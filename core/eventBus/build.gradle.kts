import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.LocalDate
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeCompiler)
    id("maven-publish")
}


kotlin {
    val isOnlyAndroid = libs.versions.isOnlyAndroid.get().toBoolean()
    val isJitpack = System.getenv("JITPACK") == "true"
    if (!isJitpack && !isOnlyAndroid) {
        jvm()
        iosArm64()
        iosSimulatorArm64()
    }
    android {
        namespace = "com.muc.eventbus"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.mold.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.kotlin.logging)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.atomicfu)
        }
        androidMain.dependencies {
            implementation(libs.slf4j.simple)
        }
        if (!isJitpack && !isOnlyAndroid) {
            jvmMain.dependencies {
                implementation(libs.slf4j.simple)
            }
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("release") {
            from(components["kotlin"])
            groupId = libs.versions.groupId.get() + ".Mold"
            artifactId = "eventBus"
            version = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
        }
    }
    repositories {
        maven { url = uri("F:/Android/WorkSpace/repo") }
    }
}