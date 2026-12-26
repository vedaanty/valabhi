plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation(kotlin("test"))
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
}
tasks.test {
    useJUnitPlatform()
    mapOf("bagOut" to "bag.out", "samplesIn" to "samples.in", "samplesOut" to "samples.out").forEach { (from, to) ->
        providers.gradleProperty(from).orNull?.let { systemProperty(to, it); outputs.upToDateWhen { false } }
    }
    testLogging.showStandardStreams = providers.gradleProperty("samplesIn").isPresent
}
