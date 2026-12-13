plugins {
    kotlin("jvm") version "2.5.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    // 3D-сцена (спека 005): контекст OpenGL и матричная математика.
    // Нативы — под Windows: проект собирается и запускается на Windows,
    // Android-модуля пока нет, и для него эти зависимости придётся брать свои.
    implementation(libs.lwjgl.core)
    implementation(libs.lwjgl.glfw)
    implementation(libs.lwjgl.opengl)
    implementation(libs.joml)
    // Нативы каталог версий описывать не умеет (classifier ему неизвестен),
    // поэтому здесь их объявляем руками — той же версией, что и jar-ы выше.
    val lwjgl = libs.versions.lwjgl.get()
    runtimeOnly("org.lwjgl:lwjgl:$lwjgl:natives-windows")
    runtimeOnly("org.lwjgl:lwjgl-glfw:$lwjgl:natives-windows")
    runtimeOnly("org.lwjgl:lwjgl-opengl:$lwjgl:natives-windows")

    // Тесты на логику кадров: позы и тайминги удара не требуют GL,
    // поэтому проверяются обычным юнит-тестом.
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "com.game.nightdelve.ui.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
    }
}
