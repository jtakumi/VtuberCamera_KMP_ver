import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.nio.file.Files

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val localReleaseSigningProperties = rootProject.file("release-signing.properties")
    .takeIf { it.isFile }
    ?.let { propertiesFile ->
        Properties().apply {
            propertiesFile.inputStream().use(::load)
        }
    }
val releaseStoreFilePath = providers.gradleProperty("releaseStoreFile")
    .orElse(providers.environmentVariable("RELEASE_STORE_FILE"))
    .orElse(localReleaseSigningProperties?.getProperty("releaseStoreFile") ?: "")
    .orNull
val releaseStorePassword = providers.gradleProperty("releaseStorePassword")
    .orElse(providers.environmentVariable("RELEASE_STORE_PASSWORD"))
    .orElse(localReleaseSigningProperties?.getProperty("releaseStorePassword") ?: "")
    .orNull
val releaseKeyAlias = providers.gradleProperty("releaseKeyAlias")
    .orElse(providers.environmentVariable("RELEASE_KEY_ALIAS"))
    .orElse(localReleaseSigningProperties?.getProperty("releaseKeyAlias") ?: "")
    .orNull
val releaseKeyPassword = providers.gradleProperty("releaseKeyPassword")
    .orElse(providers.environmentVariable("RELEASE_KEY_PASSWORD"))
    .orElse(localReleaseSigningProperties?.getProperty("releaseKeyPassword") ?: "")
    .orNull
val releaseSigningConfigured = listOf(
    releaseStoreFilePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }
    
    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.exifinterface)
            implementation(libs.mlkit.face.detection)
            implementation(libs.filament.android)
            implementation(libs.filament.utils.android)
            implementation(libs.gltfio.android)
        }
        androidUnitTest.dependencies {
            implementation(libs.kotlin.testJunit)
            implementation(libs.junit)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.coroutines.get()}")
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.animation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.coroutines.get()}")
            implementation(libs.turbine)
        }
    }
}

android {
    namespace = "io.github.jtakumi.vtubercamera"
    // API 37 の SDK Platform は "android-37.0" としてインストールされるため、マイナー API レベル付きで指定する。
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "jtakumi.vtubercamera"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 17
        versionName = "1.1.0"
    }
    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            pickFirsts += "**/libc++_shared.so"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(libs.compose.uiTooling)
}

fun nextDatedArtifact(directory: java.io.File, extension: String): java.io.File {
    val today = LocalDate.now(ZoneId.of("Asia/Tokyo"))
        .format(DateTimeFormatter.BASIC_ISO_DATE)

    var number = 1
    var destination: java.io.File
    do {
        destination = directory.resolve("VtuberCamera_${today}_${number}.${extension}")
        number++
    } while (destination.exists())

    return destination
}

tasks.register("saveReleaseApkWithDate") {
    dependsOn("assembleRelease")

    doLast {
        val apkDir = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val sourceApk = apkDir.resolve("composeApp-release.apk")
        check(sourceApk.isFile) {
            "コピー元のAPKが見つかりません: ${sourceApk.absolutePath}"
        }

        val destination = nextDatedArtifact(apkDir, "apk")
        Files.move(sourceApk.toPath(), destination.toPath())
        println("APKをリネームしました: ${destination.absolutePath}")
    }
}

tasks.register("saveReleaseBundleWithDate") {
    dependsOn("bundleRelease")

    doLast {
        val bundleDir = layout.buildDirectory.dir("outputs/bundle/release").get().asFile
        val sourceBundle = bundleDir.resolve("composeApp-release.aab")
        check(sourceBundle.isFile) {
            "コピー元のAABが見つかりません: ${sourceBundle.absolutePath}"
        }

        val destination = nextDatedArtifact(bundleDir, "aab")
        Files.move(sourceBundle.toPath(), destination.toPath())
        println("AABをリネームしました: ${destination.absolutePath}")
    }
}
