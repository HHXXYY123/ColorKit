buildscript {
    repositories { mavenCentral(); google() }
    dependencies {
        classpath("com.android.tools:r8:9.5.39")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}
plugins {
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
