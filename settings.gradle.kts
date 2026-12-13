rootProject.name = "nightdelve"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

// core — чистая логика игры, без UI и без фреймворков.
// sim  — headless-симулятор для проверки баланса на тысячах боёв.
// Позже: ui (Compose), android, server.
include("core", "sim", "ui")
