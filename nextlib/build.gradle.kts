plugins {
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.mavenPublish) apply false
}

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

subprojects {
    plugins.withId(rootProject.libs.plugins.mavenPublish.get().pluginId) {
        configure<com.vanniktech.maven.publish.MavenPublishBaseExtension> {
            publishToMavenCentral()
            signAllPublications()
            coordinates(
                groupId = "io.github.anilbeesetti",
                artifactId = property("POM_ARTIFACT_ID") as String,
                version = "${libs.versions.androidxMedia3.get()}-0.19.0"
            )

            pom {
                name = property("POM_NAME") as String
                description = property("POM_DESCRIPTION") as String
                url = "https://github.com/anilbeesetti/nextlib"

                licenses {
                    license {
                        name = "GNU General Public License v3.0"
                        url = "https://www.gnu.org/licenses/gpl-3.0.html"
                        distribution = "repo"
                    }
                }
                developers {
                    developer {
                        id = "anilbeesetti"
                        name = "Anil Kumar Beesetti"
                    }
                }
                scm {
                    url = "https://github.com/anilbeesetti/nextlib"
                }
            }
        }
    }
}
