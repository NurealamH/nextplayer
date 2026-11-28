import java.io.File
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.koin.compiler)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use(::load)
    }
}

android {
    namespace = "dev.anilbeesetti.nextplayer"

    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        applicationId = "com.virtuallabs.mxpro"
        versionCode = 100
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.android.jvm.get().toInt())
        targetCompatibility = JavaVersion.toVersion(libs.versions.android.jvm.get().toInt())
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("${project.rootDir}/app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

        create("release") {
            val storeFilePath = keystoreProperties.getProperty("storeFile")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = rootProject.file(storeFilePath)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }

        getByName("debug") {
            isDebuggable = true
            applicationIdSuffix = ".debug"
        }

        create("release-with-debug-signing") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".release"
            matchingFallbacks.add("release")
        }
    }

    splits {
        abi {
            //noinspection WrongGradleMethod
            val isBuildingBundle = gradle.startParameter.taskNames.any {
                it.lowercase().contains("bundle")
            }

            isEnable = !isBuildingBundle
            reset()
            include(
                "armeabi-v7a",
                "arm64-v8a",
                "x86",
                "x86_64",
            )
            isUniversalApk = true
        }
    }

    packaging {
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
            // Picnic signature data from Bouncy Castle; SSH never negotiates Picnic.
            excludes.add("/org/bouncycastle/pqc/legacy/picnic/**")
        }
    }

    dependenciesInfo {
        // Disables dependency metadata when building APKs.
        includeInApk = false
        // Disables dependency metadata when building Android App Bundles.
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.android.jvm.get()))
    }
}

dependencies {

    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:media"))
    implementation(project(":core:model"))
    implementation(project(":core:ui"))
    implementation(project(":feature:network"))
    implementation(project(":feature:playlist"))
    implementation(project(":feature:videopicker"))
    implementation(project(":feature:player"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtimeCompose)

    implementation(libs.google.android.material)
    implementation(libs.androidx.core.splashscreen)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.reorderable)

    // Koin
    implementation(libs.koin.android)
    implementation(libs.koin.annotations)
    implementation(libs.koin.compose.viewmodel)

    implementation(libs.accompanist.permissions)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.documentfile)
    implementation(libs.zxing.core)

    implementation(libs.github.anilbeesetti.nextlib.mediainfo)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    androidTestImplementation(project(":core:domain"))
    androidTestImplementation(libs.androidx.datastore.core)
    androidTestImplementation(libs.androidx.media3.session)
    androidTestImplementation(libs.androidx.media3.ui)
    androidTestImplementation(libs.androidx.media3.datasource)
    androidTestImplementation(libs.androidx.media3.exoplayer)
    androidTestImplementation(libs.github.anilbeesetti.nextlib.media3ext)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestImplementation(libs.androidx.compose.ui.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.testManifest)
}

fun registerCopyApkTask(buildTypeName: String) {
    val capitalized = buildTypeName.replaceFirstChar { it.uppercase() }
    val versionName = android.defaultConfig.versionName ?: "0.21.0"
    val apkDir = layout.buildDirectory.dir("outputs/apk/$buildTypeName")
    val rootProjectDir = rootProject.projectDir
    val taskName = "copy${capitalized}Apk"

    tasks.register(taskName) {
        doLast {
            val dir = apkDir.get().asFile
            val apkFiles = dir.listFiles { file ->
                file.isFile && file.extension.equals(
                    "apk",
                    ignoreCase = true,
                )
            }?.toList().orEmpty()
            val sourceApk = apkFiles.firstOrNull {
                it.name.contains(
                    "universal",
                    ignoreCase = true,
                )
            } ?: apkFiles.maxByOrNull { it.length() }
            if (sourceApk == null || !sourceApk.exists()) {
                println("MXPro APK copy skipped: no APK found in ${dir.absolutePath}")
                return@doLast
            }
            val destFile = File(
                rootProjectDir,
                "MXPro-v$versionName-$buildTypeName.apk",
            )
            sourceApk.copyTo(
                destFile,
                overwrite = true,
            )
            println("MXPro APK copied to: ${destFile.absolutePath}")
        }
    }

    tasks.matching { it.name == "assemble$capitalized" }.configureEach {
        finalizedBy(taskName)
    }
}

fun registerCopyAabTask() {
    val versionName = android.defaultConfig.versionName ?: "1.0.0"
    val bundleDir = layout.buildDirectory.dir("outputs/bundle/release")
    val rootProjectDir = rootProject.projectDir
    val taskName = "copyReleaseAab"

    tasks.register(taskName) {
        doLast {
            val dir = bundleDir.get().asFile
            val aabFiles = dir.listFiles { file ->
                file.isFile && file.extension.equals(
                    "aab",
                    ignoreCase = true,
                )
            }?.toList().orEmpty()
            val sourceAab = aabFiles.maxByOrNull { it.length() }
            if (sourceAab == null || !sourceAab.exists()) {
                println("MXPro AAB copy skipped: no AAB found in ${dir.absolutePath}")
                return@doLast
            }
            val destFile = File(
                rootProjectDir,
                "MXPro-v$versionName-release.aab",
            )
            sourceAab.copyTo(
                destFile,
                overwrite = true,
            )
            println("MXPro AAB copied to: ${destFile.absolutePath}")
        }
    }

    tasks.matching { it.name == "bundleRelease" }.configureEach {
        finalizedBy(taskName)
    }
}

registerCopyApkTask(buildTypeName = "debug")
registerCopyApkTask(buildTypeName = "release")
registerCopyAabTask()
