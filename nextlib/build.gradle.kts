buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    }
}

plugins {
    alias(libs.plugins.androidLibrary) apply false
}

// Shared FFmpeg artifacts directory consumed by the native builds.
// Complete prebuilts checked out next to this repository (Esper's prebuilt/ffmpeg)
// take precedence; otherwise the artifacts built by ffmpeg/setup.sh are used.
val ffmpegAbis = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
val ffmpegLibraries = listOf("avutil", "avcodec", "avformat", "swresample", "swscale", "ass")
val ffmpegPrebuiltDir = rootProject.file("../prebuilt/ffmpeg")
val ffmpegBuildOutputDir = rootProject.file("ffmpeg/output")
val prebuiltFfmpegAvailable = ffmpegAbis.all { abi ->
    ffmpegLibraries.all { library ->
        rootProject.file("../prebuilt/ffmpeg/lib/$abi/lib$library.so").isFile &&
            rootProject.file("../prebuilt/ffmpeg/include/$abi/libavcodec").isDirectory
    }
} && rootProject.file("../prebuilt/ffmpeg/licenses").isDirectory
val ffmpegArtifactsDir = if (prebuiltFfmpegAvailable) ffmpegPrebuiltDir else ffmpegBuildOutputDir

extensions.add("ffmpegArtifactsDir", ffmpegArtifactsDir)
extensions.add("prebuiltFfmpegAvailable", prebuiltFfmpegAvailable)

if (prebuiltFfmpegAvailable) {
    // Keep the producer task name so module wiring stays unchanged, but consume
    // the existing prebuilts instead of running the native FFmpeg build.
    tasks.register("ffmpegSetup") {
        group = "build"
        description = "Use the FFmpeg prebuilts in $ffmpegPrebuiltDir"
        outputs.upToDateWhen { true }
    }
} else {
// One shared producer for both modules, including parallel Gradle builds.
val ffmpegSetup = tasks.register<Exec>("ffmpegSetup") {
    group = "build"
    description = "Build native media libraries for all Android ABIs"
    workingDir = file("ffmpeg")
    val sdkDirectory = providers.fileContents(layout.projectDirectory.file("local.properties"))
        .asText.orElse("").map { contents ->
            java.util.Properties().apply { load(contents.reader()) }.getProperty("sdk.dir", "")
        }.get().ifBlank {
            providers.environmentVariable("ANDROID_HOME")
                .orElse(providers.environmentVariable("ANDROID_SDK_ROOT")).getOrElse("")
        }
    val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
    val processSdkDirectory = if (isWindows && sdkDirectory.isNotBlank()) {
        file(sdkDirectory).absolutePath
    } else {
        sdkDirectory
    }
    environment("ANDROID_HOME", processSdkDirectory)
    if (isWindows) {
        val msysRoot = sequenceOf(
            providers.environmentVariable("MSYS2_HOME").orNull?.let(::file),
            providers.environmentVariable("LOCALAPPDATA").orNull
                ?.let { file("$it/Programs/MSYS2") },
            file("C:/msys64")
        ).filterNotNull().firstOrNull { file("$it/usr/bin/bash.exe").isFile }
            ?: throw GradleException(
                "MSYS2 was not found. Set MSYS2_HOME to its installation directory."
            )
        val msysBash = file("$msysRoot/usr/bin/bash.exe")
        val inheritedPath = providers.environmentVariable("PATH").orElse("").get()
        environment("MSYSTEM", "MINGW64")
        environment("MSYS2_PATH_TYPE", "inherit")
        environment("CHERE_INVOKING", "1")
        environment(
            "PATH",
            listOf("$msysRoot/mingw64/bin", "$msysRoot/usr/bin", inheritedPath)
                .joinToString(java.io.File.pathSeparator)
        )
        commandLine(msysBash.absolutePath, "setup.sh")
    } else {
        commandLine("bash", "setup.sh")
    }
    environment("ANDROID_NDK_VERSION", libs.versions.ndk.get())
    environment("ANDROID_CMAKE_VERSION", libs.versions.cmake.get())
    inputs.file(file("ffmpeg/setup.sh"))
    inputs.property("ndkVersion", libs.versions.ndk.get())
    inputs.property("cmakeVersion", libs.versions.cmake.get())
    outputs.dir(file("ffmpeg/output"))
}
}
