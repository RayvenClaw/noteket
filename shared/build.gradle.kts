plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.android.lint)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Everything that Android and iOS have in common, and what each of them does in its own way.
kotlin {
    android {
        namespace = "at.linuxio.noteket.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 29
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
        lint {
            abortOnError = true
            // the platform's own reader of EXIF data does for JPEG files
            disable += listOf("ExifInterface", "UseKtx")
        }
    }
    // A Mac is needed only to put the framework together; everything is compiled, and so checked, on Linux too.
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
            linkerOpts("-lsqlite3")
            binaryOption("bundleId", "at.linuxio.noteket.shared")
        }
        it.binaries.all { linkerOpts("-lsqlite3") }
    }
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    sourceSets {
        all { languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi") }
        commonMain.dependencies {
            api(libs.mp.ui)
            api(libs.mp.foundation)
            implementation(libs.mp.material3)
            implementation(libs.mp.lifecycle)
            api(libs.datetime)
            api(libs.coroutines.core)
            api(libs.room.runtime)
            implementation(libs.serialization.json)
        }
        androidMain.dependencies {
            implementation(libs.activity.compose)
            implementation(libs.core)
            implementation(libs.room.ktx)
            implementation(libs.coroutines.android)
        }
        iosMain.dependencies {
            implementation(libs.mp.backhandler)
            implementation(libs.sqlite.framework)
        }
        iosTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    for (target in listOf("Android", "IosArm64", "IosSimulatorArm64")) add("ksp$target", libs.room.compiler)
}

// the simulator hands on what begins like this
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
    environment("SIMCTL_CHILD_FIXTURES", "$projectDir/fixtures")
}
