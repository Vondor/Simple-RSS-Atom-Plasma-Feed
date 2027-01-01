// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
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
        buildConfigField("String", "PRIVACY_URL", quoted(brand.getProperty("privacyUrl")))
        buildConfigField("String", "ISSUES_URL", quoted(brand.getProperty("issuesUrl")))
    }

    buildTypes {
        debug {
            resValue("string", "app_name", brand.getProperty("name") + " (Test)")
        }
        release {
            // Not signed here: the key belongs to the owner (RELEASE.md).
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

    // Of the libraries' texts, only those in the app's languages: Android would otherwise
    // count French as one the app has, and prefer it to the user's second language.
    androidResources {
        localeFilters += listOf("en", "de", "b+tlh", "b+qya")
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

/** Writes the licence texts and the list of the libraries in the app, for its About page. */
abstract class LicenceAssets : DefaultTask() {
    /** Every library in the app, also those that others bring along; tests are not in it. */
    @get:Input
    abstract val root: Property<ResolvedComponentResult>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val approvedFile: RegularFileProperty

    /** File name in the app to the text. */
    @get:Input
    abstract val texts: MapProperty<String, String>

    @get:OutputDirectory
    abstract val folder: DirectoryProperty

    @TaskAction
    fun write() {
        // "group:name  # licence: X" in the approved list; all others are Apache-2.0, as it says at its top.
        val others =
            approvedFile
                .get()
                .asFile
                .readLines()
                .filter { "# licence: " in it }
                .associate { it.substringBefore('#').trim() to it.substringAfter("# licence: ").trim() }
        val found = sortedMapOf<String, String>()
        val seen = mutableSetOf<ComponentIdentifier>()
        val queue = ArrayDeque(listOf(root.get()))
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            if (!seen.add(component.id)) continue
            component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue += it.selected }
            val id = component.id as? ModuleComponentIdentifier ?: continue
            // A list of versions, not a library.
            if (id.module.endsWith("-bom")) continue
            val name = "${id.group}:${id.module}"
            found[name] = "$name ${id.version} ${others[name] ?: "Apache-2.0"}"
        }
        // Many libraries come as two packages, "ui" and "ui-android"; one line says it all.
        found.keys.removeAll {
            it.removeSuffix("-android").removeSuffix("-jvm").let { base ->
                base != it &&
                    base in found
            }
        }
        val target = folder.get().asFile.resolve("licences")
        target.deleteRecursively()
        target.mkdirs()
        target.resolve("libraries.txt").writeText(found.values.joinToString("\n", postfix = "\n"))
        texts.get().forEach { (name, text) -> target.resolve(name).writeText(text) }
    }
}

// A build type can only add to the id, and the test id is a different one.
androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    variant.applicationId = brand.getProperty("testApplicationId")
}

androidComponents.onVariants { variant ->
    val name = variant.name.replaceFirstChar { it.uppercase() }
    val assets =
        tasks.register<LicenceAssets>("write${name}LicenceAssets") {
            root = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
            approvedFile = rootProject.layout.projectDirectory.file("gradle/approved-dependencies.txt")
            val android = rootProject.layout.projectDirectory
            mapOf(
                "gpl.txt" to android.file("../LICENSE"),
                "app-stores.md" to android.file("LICENSE-APP-STORE.md"),
                "apache.txt" to android.file("gradle/licences/LICENSE-Apache-2.0.txt"),
                "bsd.txt" to android.file("gradle/licences/LICENSE-protobuf.txt"),
            ).forEach { (file, source) -> texts.put(file, providers.fileContents(source).asText) }
        }
    variant.sources.assets?.addGeneratedSourceDirectory(assets, LicenceAssets::folder)
}
