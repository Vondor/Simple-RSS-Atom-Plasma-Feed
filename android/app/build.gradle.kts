// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun properties(text: Provider<String>): Provider<Properties> = text.map { Properties().apply { load(it.reader()) } }

fun quoted(text: String) = "\"$text\""

val brandFile = rootProject.layout.projectDirectory.file("brand.properties")
val brand = properties(providers.fileContents(brandFile).asText).get()

// Name and code from git, or from version.properties in a source archive.
val version =
    properties(
        providers
            .exec {
                workingDir = rootDir
                commandLine("sh", "tools/build-version.sh", "--properties")
            }.standardOutput.asText,
    ).get()

android {
    // The package of the code, not the application id: that is in brand.properties.
    namespace = "io.github.vondor.simplerssfeed"
    // Compose 1.13 asks for at least 37.1.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = brand.getProperty("applicationId")
        minSdk = 28
        targetSdk = 36
        versionName = version.getProperty("versionName")
        versionCode = version.getProperty("versionCode").toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "REPOSITORY_URL", quoted(brand.getProperty("repositoryUrl")))
        buildConfigField("String", "ISSUES_URL", quoted(brand.getProperty("issuesUrl")))
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".test"
            resValue("string", "app_name", brand.getProperty("name") + " (Test)")
        }
        release {
            // Not signed here: the release key belongs to the owner.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            resValue("string", "app_name", brand.getProperty("name"))
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Google's encrypted dependency list is unreadable for everyone else; F-Droid refuses it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // All languages stay in the app, so its own language choice always works.
    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        warningsAsErrors = true
        // Versions are pinned and approved in THIRD_PARTY.md; target 36 is on purpose.
        disable += listOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi")
    }
}

// Android has its own HTTP code behind the JDK's classes, so the feed loader's tests run there too.
android.sourceSets.named("androidTest") {
    kotlin.directories += listOf("../core/src/testServer/kotlin", "../core/src/phoneTest/kotlin")
}

android.sourceSets.named("test") {
    kotlin.directories += "../core/src/testServer/kotlin"
}

dependencies {
    if (findProject(":core") != null) {
        implementation(project(":core"))
    }
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.core)
    implementation(libs.datastore)
    implementation(libs.serialization.json)
    implementation(libs.work.runtime)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext.junit)
}
