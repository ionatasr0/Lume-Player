plugins {
    kotlin("jvm") version "2.4.21"
    application
}

repositories {
    mavenCentral()
    maven("https://jitpack.io") {
        content {
            includeGroup("com.github.MetrolistGroup.innertubex")
            includeGroup("com.github.MetrolistGroup.quackjs")
        }
    }
}

dependencies {
    implementation("com.github.MetrolistGroup.innertubex:innertubex:v0.11.6")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir("../../app/src/main/kotlin/com/interbus/ondaplayer/online")
    kotlin.include("MusicCatalog.kt", "YouTubeSelection.kt", "Http400Probe.kt")
}

application { mainClass.set("com.interbus.ondaplayer.online.Http400ProbeKt") }
