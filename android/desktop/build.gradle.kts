import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

// The Windows program. It compiles the same source files as the phone app (src/main of app, core-data and design) with its own small
// platform part in this folder. The same -PappVersion and -PreleasesRepo as the phone app.
val appVersion = (findProperty("appVersion") as String?)?.removePrefix("v") ?: "0.1.0"
val releasesRepo = (findProperty("releasesRepo") as String?).orEmpty()

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

/** R.string and R.plurals as plain numbers from the phone app's strings.xml, so both programs use one set of English and Greek texts. */
abstract class StringIds : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val strings: RegularFileProperty
    @get:Input abstract val pkg: Property<String>
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction fun write() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(strings.get().asFile).documentElement.childNodes
        val names = (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<org.w3c.dom.Element>()
        fun ids(tag: String, first: Int) = names.filter { it.tagName == tag }.mapIndexed { i, e -> "        const val ${e.getAttribute("name")} = ${first + i}" }.joinToString("\n")
        val text = "package ${pkg.get()}\n\n/** Made from strings.xml by the build. */\nobject R {\n    object string {\n${ids("string", 1)}\n    }\n    object plurals {\n${ids("plurals", 100_001)}\n    }\n}\n"
        val file = out.get().asFile.resolve("R.kt")
        file.parentFile.mkdirs(); file.writeText(text)
    }
}
val res = rootProject.file("app/src/main/res")
val stringIds = tasks.register<StringIds>("stringIds") {
    strings.set(res.resolve("values/strings.xml")); pkg.set("dev.bookah.calendar"); out.set(layout.buildDirectory.dir("generated/ids"))
}

sourceSets {
    main {
        kotlin.srcDirs("../app/src/main/kotlin", "../app/src/sample/kotlin", "../core-data/src/main/kotlin", "../design/src/main/kotlin", stringIds)
    }
    // the shared tests run here too, on the code as the Windows program compiles it (MonthArtTest is about Android resources)
    test { kotlin.srcDirs("../app/src/test/kotlin", "../core-data/src/test/kotlin"); kotlin.exclude("**/MonthArtTest.kt", "**/Live*Test.kt") }
}
tasks.processResources {
    from(res) { include("values/strings.xml", "values-el/strings.xml", "drawable-nodpi/*.webp", "raw/licenses.txt"); into("res") }
}

dependencies {
    implementation(libs.compose.desktop.windows)
    implementation(libs.compose.desktop.material3)
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.biweekly)
    implementation(libs.sqlite.jdbc)
    implementation(libs.jna.platform)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test { maxParallelForks = 2; testLogging.showStandardStreams = true }

compose.desktop {
    application {
        // Packing needs a full JDK 17 with jpackage: -PjpackageJdk=C:/path/to/jdk-17
        providers.gradleProperty("jpackageJdk").orNull?.let { javaHome = it }
        mainClass = "dev.bookah.calendar.desktop.MainKt"
        jvmArgs += listOf("-Xmx512m", "-Xms48m", "-XX:MaxHeapFreeRatio=30", "-XX:MinHeapFreeRatio=10", "-Dsun.java2d.d3d=false", "-Dbookah.version=$appVersion", "-Dbookah.releases=$releasesRepo")
        nativeDistributions {
            targetFormats(TargetFormat.AppImage)
            packageName = "BookahCalendar"
            packageVersion = appVersion.substringBefore('-')
            description = "BookahCalendar"
            vendor = "BOOKAH"
            modules("java.sql", "java.naming", "jdk.unsupported", "jdk.crypto.ec")
            windows { file("icon.ico").takeIf { it.exists() }?.let { iconFile.set(it) } }
        }
        buildTypes.release.proguard { isEnabled.set(false) }
    }
}
