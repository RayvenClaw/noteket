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

// The licences the app shows are the files of this repository, so that there is one copy of each.
abstract class Licences : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection

    /** Name of the file to what the app calls it, in the order in which they are shown. */
    @get:Input
    abstract val titles: MapProperty<String, String>

    @get:Input
    abstract val value: Property<String>

    @get:OutputDirectory
    abstract val into: DirectoryProperty

    @TaskAction
    fun write() {
        fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n") + "\""
        val files = texts.files.associateBy { it.name }
        check(files.keys == titles.get().keys) { "Each licence needs a title, and each title a licence: ${files.keys} and ${titles.get().keys}" }
        val list = titles.get().map { (file, title) -> "    Licence(${quote(title)}, ${quote(files.getValue(file).readText())})," }
        into.get().file("${value.get()}.kt").asFile.writeText(
            "package at.linuxio.noteket.phone\n\ninternal val ${value.get()} = listOf(\n${list.joinToString("\n")}\n)\n",
        )
    }
}

fun licences(name: String, folder: String, titles: Map<String, String>, vararg more: String) = tasks.register<Licences>("${name}Texts") {
    texts.from(fileTree(rootDir.resolve(folder)) { include("*.txt") }, more.map { rootDir.resolve(it) })
    this.titles.set(titles)
    value.set(name)
    into.set(layout.buildDirectory.dir("generated/licences/$name"))
}

val usualLicences = licences(
    "usualLicences", "licences",
    linkedMapOf(
        "LICENSE" to "noteket", "apache-2.0.txt" to "Apache License 2.0: Kotlin, AndroidX, Compose, Room", "kotlin.txt" to "Kotlin, and what is in it",
        "threetenbp.txt" to "ThreeTenBp, in Kotlin's dates and times", "lucide.txt" to "Icons by Lucide",
    ),
    "LICENSE",
)
// what Compose Multiplatform brings along to draw with, where the phone has nothing of its own for it
val appleLicences = licences(
    "appleLicences", "licences/ios",
    linkedMapOf(
        "skia.txt" to "Skia", "icu.txt" to "ICU", "harfbuzz.txt" to "HarfBuzz", "libpng.txt" to "libpng", "libjpeg-turbo.txt" to "libjpeg-turbo",
        "libwebp.txt" to "libwebp", "expat.txt" to "Expat", "zlib.txt" to "zlib",
        "wuffs.txt" to "Wuffs", "spider-symbol.txt" to "Spider Symbol, a font in Skia",
    ),
)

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
        commonMain { kotlin.srcDir(usualLicences) }
        iosMain { kotlin.srcDir(appleLicences) }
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
