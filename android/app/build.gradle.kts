import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use(::load)
    }
}

val appName = "Brandy"

android {
    namespace = "com.glassous.brandy"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    // Compress the APK download. Android extracts the native library for the installed ABI.
    packaging {
        jniLibs.useLegacyPackaging = true
        dex.useLegacyPackaging = true
    }
    // Optional per-ABI packages alongside the universal APK. Keep normal IDE builds single-output.
    splits.abi {
        isEnable = providers.gradleProperty("brandySplitApks").orNull == "true"
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        isUniversalApk = true
    }
    defaultConfig {
        applicationId = "com.glassous.brandy"
        minSdk = 33
        targetSdk = 36
        versionCode = 2
        versionName = "2.0"
        manifestPlaceholders["appName"] = appName
        buildConfigField("String", "API_BASE", "\"https://brandy.glassous.top\"")
    }
    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                val storeFilePath = keystoreProps.getProperty("storeFile")
                if (!storeFilePath.isNullOrBlank()) {
                    storeFile = rootProject.file(storeFilePath)
                }
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appName"] = "Brandy Debug"
            val base = providers.gradleProperty("brandyApiBase").orElse("https://brandy.glassous.top").get()
            require(base.matches(Regex("https?://[A-Za-z0-9.:-]+/?"))) { "Invalid debug API base" }
            buildConfigField("String", "API_BASE", "\"${base.trimEnd('/')}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
            freeCompilerArgs.addAll(
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            )
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            val version = output.versionName.orNull ?: "2.0"
            val abi = output.filters.firstOrNull { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }
                ?.let { "-${it.identifier}" }.orEmpty()
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)
                ?.outputFileName
                ?.set("$appName-release-$version$abi.apk")
        }
    }
}

dependencies {
    implementation("io.github.webrtc-sdk:android:150.7871.10")
    testImplementation("org.json:json:20240303")
    implementation(project(":gles-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.video)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.embedded)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.jellyfin.media3.ffmpeg)
    implementation(libs.material.color.utilities)
    implementation(libs.androidx.palette.ktx)
    implementation(libs.androidx.exifinterface)
    testImplementation(libs.junit)
}
