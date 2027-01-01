// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

// Lets this folder be built and tested alone, without the Android SDK:
// gradle -p android/core test. When the app's build includes it as the module
// ":core", Gradle ignores this file and the app's settings apply.
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "core"
