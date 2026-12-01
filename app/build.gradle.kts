import java.io.File
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing comes from the signing folder: signing/keystore.properties and the key next to
// it (storeFile is relative to that folder). The folder is ignored by Git; build-release.bat
// creates it on the first release and moves the files of older versions into it. It can live
// elsewhere: set the environment variable POCKETARCADE_SIGNING_DIR (for example in build-local.bat).
// A keystore.properties left in the project root by older versions is still read as a fallback.
val signingDir: File = System.getenv("POCKETARCADE_SIGNING_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
    ?: rootProject.file("signing")
val keystorePropertiesFile: File = listOf(File(signingDir, "keystore.properties"), rootProject.file("keystore.properties"))
    .firstOrNull { it.isFile } ?: File(signingDir, "keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.isFile) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}
val hasReleaseKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !keystoreProperties.getProperty(it).isNullOrBlank() }

android {
    namespace = "com.vislupus.pocketarcade"
    compileSdk = 35

    defaultConfig {
        // The application ID is a compatibility contract: never change it after the first release.
        applicationId = "com.vislupus.pocketarcade"
        minSdk = 26
        targetSdk = 35
        // Bump versionCode for every distributed build; keep versionName human readable.
        versionCode = 4
        versionName = "1.3.0"
        // Only the two shipped languages are packaged.
        resourceConfigurations += listOf("en", "bg")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = keystorePropertiesFile.parentFile.resolve(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Only the owner's release key signs a release. There is no debug-key fallback:
            // without signing/keystore.properties the release tasks stop with an explanation (see below).
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            // Lets a debug build live next to the installed release without touching its data.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            // Kotlin metadata that is only read by kotlin-reflect, which this app does not use.
            excludes += setOf("kotlin/**", "META-INF/*.kotlin_module", "META-INF/*.version", "DebugProbesKt.bin")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // The app itself has no library dependencies (framework APIs + Kotlin standard library only).
    testImplementation("junit:junit:4.13.2")
}

gradle.taskGraph.whenReady {
    val buildsRelease = allTasks.any { task ->
        task.project == project && task.name.contains("Release") &&
            (task.name.startsWith("assemble") || task.name.startsWith("package") || task.name.startsWith("bundle"))
    }
    if (buildsRelease && !hasReleaseKey) {
        throw GradleException(
            "Release signing is not configured. Run build-release.bat: it sets up the signing " +
                "folder by itself (or copy your existing signing folder into the project). " +
                "A release is never signed with the debug key.",
        )
    }
}
