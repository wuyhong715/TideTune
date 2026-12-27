plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jsoup:jsoup:1.21.2")
    compileOnly("org.json:json:20240303")

    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    inputs.file("../app/src/main/assets/collection.json")
    inputs.dir("../app/src/main/assets/catalogs")
}

// Kept outside the repeatable test suite because the providers may throttle or go offline.
tasks.register<JavaExec>("catalogProbe") {
    group = "verification"
    description = "Check live search metadata and HEAD responses without downloading audio."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("io.github.wuyhong715.tidetune.engine.CatalogProbe")
    maxHeapSize = "128m"
}

tasks.register<JavaExec>("musicLibProbe") {
    group = "verification"
    description = "Report live music-lib search availability without sending cookies or accessing audio."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("io.github.wuyhong715.tidetune.engine.MusicLibProbe")
    maxHeapSize = "128m"
}
