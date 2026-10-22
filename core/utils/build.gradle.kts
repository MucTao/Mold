import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.LocalDate
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinxSerialization)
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
        namespace = "org.muc.mold.utils"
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
            implementation(libs.kotlin.logging)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.androidx.dataStore)
            implementation(libs.androidx.dataStore.preferences)
            implementation(libs.androidx.lifecycle.runtime)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.atomicfu)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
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
            artifactId = "utils"
            version = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
        }
    }
    repositories {
        maven { url = uri("F:/Android/WorkSpace/repo") }
    }
}