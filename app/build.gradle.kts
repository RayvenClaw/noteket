import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

// 1.2.3 -> 1002003; Android installs only versions with a higher code
val version = providers.gradleProperty("appVersion").getOrElse("0.3.0")
val versionNumber = version.substringBefore('-').split('.').map(String::toInt).let { (a, b, c) -> a * 1_000_000 + b * 1_000 + c }

android {
    namespace = "at.linuxio.noteket"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "at.linuxio.noteket"
        minSdk = 29
        targetSdk = 36
        versionCode = versionNumber
        versionName = version
    }

    // the key stays outside of the repository: scripts/new-signing-key.sh
    val keystore = providers.environmentVariable("NOTEKET_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("NOTEKET_KEYSTORE_PASSWORD").get()
                keyAlias = "noteket"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // the list of dependencies that Google can read is not wanted in the APK
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // ./gradlew test -Pscreenshots=/some/folder makes a picture of every page
                val folder = providers.gradleProperty("screenshots").getOrElse("")
                it.systemProperty("screenshots", folder)
                it.systemProperty("profile", providers.gradleProperty("profile").getOrElse("false"))
                it.systemProperty("roborazzi.test.record", folder.isNotEmpty().toString())
            }
        }
    }

    lint {
        abortOnError = true
        // the platform's own reader of EXIF data does for JPEG files; targetSdk goes up once the new version was tried
        disable += listOf("ExifInterface", "OldTargetApi", "UnusedAttribute", "UseKtx")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    ksp(libs.room.compiler)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.test.manifest)
}

// The promise of the app is that nothing leaves the phone. Without the permission for the network Android itself
// keeps it, so no dependency may ever bring that permission in: this looks at the manifest that is really built.
abstract class NoNetwork : DefaultTask() {
    @get:InputFile
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun check() {
        val text = manifest.get().asFile.readText()
        val found = listOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "CHANGE_NETWORK_STATE", "AD_ID")
            .filter { Regex("uses-permission[^>]*\\.$it\"").containsMatchIn(text) }
        check(found.isEmpty()) { "The app must not be able to use the network, but its manifest asks for $found" }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar(Char::uppercase)
        val check = tasks.register<NoNetwork>("checkNoNetwork$name") {
            manifest.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST))
        }
        tasks.matching { it.name == "assemble$name" || it.name == "test${name}UnitTest" }.configureEach { dependsOn(check) }
    }
}
