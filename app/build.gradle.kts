import com.android.build.api.variant.HostTestBuilder
import org.gradle.process.ExecOperations
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

abstract class BuildMusicLib : DefaultTask() {
    @get:InputDirectory abstract val sources: DirectoryProperty
    @get:OutputDirectory abstract val binaries: DirectoryProperty
    @get:Inject abstract val runner: ExecOperations

    @TaskAction
    fun compile() {
        runner.exec {
            workingDir(sources.get().asFile)
            commandLine("bash", "build-android.sh", binaries.get().asFile.absolutePath)
        }
    }
}

val buildMusicLib = tasks.register<BuildMusicLib>("buildMusicLib") {
    sources.set(rootProject.layout.projectDirectory.dir("musiclib"))
    binaries.set(layout.buildDirectory.dir("generated/musiclib"))
}

android {
    namespace = "io.github.wuyhong715.tidetune"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.wuyhong715.tidetune"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "io.github.wuyhong715.tidetune.TideTestRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildFeatures { compose = true }
    packaging.jniLibs {
        // The standalone search command runs from the installer-managed native directory.
        useLegacyPackaging = true
        keepDebugSymbols += "**/libmusiclib.so"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true }
}

// AGP 9 enables host tests only for the instrumentation build type by default.
androidComponents {
    onVariants {
        it.sources.jniLibs?.addGeneratedSourceDirectory(buildMusicLib, BuildMusicLib::binaries)
    }
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests.getValue(HostTestBuilder.UNIT_TEST_TYPE).enable = true
    }
}

dependencies {
    implementation(project(":engine"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.7.6")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.work:work-runtime:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    val media3 = "1.8.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.7.6")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.7.6")
}
