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

val innerTubeVersion = providers.gradleProperty("probeInnerTubeVersion").orElse("v0.11.6").get()
val ktorVersion = if (innerTubeVersion == "v0.5.2") "3.5.2" else "3.6.0"

dependencies {
    implementation("com.github.MetrolistGroup.innertubex:innertubex:$innerTubeVersion")
    implementation("io.ktor:ktor-client-okhttp:$ktorVersion")
    implementation("io.ktor:ktor-client-encoding:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir("../../app/src/main/kotlin/com/interbus/ondaplayer/online")
    kotlin.include("MusicCatalog.kt", "YouTubeSelection.kt", "Http400Probe.kt")
}

application { mainClass.set("com.interbus.ondaplayer.online.Http400ProbeKt") }
