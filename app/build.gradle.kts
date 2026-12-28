import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.ScopedArtifacts
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.InputFiles

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    jacoco
}

fun localConfigValue(name: String): String {
    val candidates = listOf(rootProject.file(".env"), rootProject.file("local.properties"))
    for (candidate in candidates) {
        if (!candidate.isFile) continue
        val line =
            candidate
                .readLines()
                .asSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("$name=") }
                ?: continue
        val value = line.substringAfter("=").trim().trim('"', '\'')
        if (value.isNotEmpty()) return value
    }
    return System.getenv(name).orEmpty()
}

fun buildConfigString(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "app.toprep"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 1
            }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.toprep"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SUPABASE_URL", buildConfigString(localConfigValue("SUPABASE_URL")))
        buildConfigField(
            "String",
            "SUPABASE_PUBLISHABLE_KEY",
            buildConfigString(localConfigValue("SUPABASE_PUBLISHABLE_KEY")),
        )
        buildConfigField(
            "String",
            "GOOGLE_SERVER_CLIENT_ID",
            buildConfigString(localConfigValue("GOOGLE_SERVER_CLIENT_ID")),
        )
        buildConfigField(
            "String",
            "PRIVACY_POLICY_URL",
            buildConfigString(localConfigValue("PRIVACY_POLICY_URL")),
        )
        buildConfigField(
            "String",
            "TERMS_URL",
            buildConfigString(localConfigValue("TERMS_URL")),
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    jvmToolchain(17)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":domain"))

    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.vico.compose.m3)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.functions)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.storage)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.androidx.googleid)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.work.testing)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

abstract class TopRepJacocoReport : JacocoReport() {
    @get:InputFiles
    abstract val compiledClassJars: ListProperty<RegularFile>

    @get:InputFiles
    abstract val compiledClassDirs: ListProperty<Directory>
}

val jacocoClassExcludes =
    listOf(
        "**/R.class",
        "**/R$*.class",
        "**/BuildConfig.*",
        "**/*_GeneratedInjector.class",
        "**/Hilt_*.class",
        "**/*_HiltComponents*.class",
        "**/Dagger*HiltComponents*.class",
        "**/*_ComponentTreeDeps.class",
        "dagger/hilt/internal/**",
    )

val jacocoTestReport =
    tasks.register<TopRepJacocoReport>("jacocoTestReport") {
        dependsOn("testDebugUnitTest")
        reports {
            xml.required.set(true)
            html.required.set(true)
            html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/test/html"))
            xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml"))
        }
        classDirectories.setFrom(
            compiledClassJars.map { jars ->
                jars.map { jar ->
                    zipTree(jar.asFile).matching { jacocoClassExcludes.forEach { exclude(it) } }
                }
            },
            compiledClassDirs.map { dirs ->
                dirs.map { dir ->
                    fileTree(dir.asFile).matching { jacocoClassExcludes.forEach { exclude(it) } }
                }
            },
        )
        sourceDirectories.setFrom(files("src/main/java"))
        executionData.setFrom(layout.buildDirectory.file("jacoco/testDebugUnitTest.exec"))
    }

tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
    inputs.dir(rootProject.layout.projectDirectory.dir("scripts"))
    systemProperty("toprep.repoRoot", rootProject.layout.projectDirectory.asFile.absolutePath)
    finalizedBy(jacocoTestReport)
}

androidComponents {
    onVariants { variant ->
        if (variant.name == "debug") {
            variant.artifacts
                .forScope(ScopedArtifacts.Scope.PROJECT)
                .use(jacocoTestReport)
                .toGet(
                    ScopedArtifact.CLASSES,
                    { task -> task.compiledClassJars },
                    { task -> task.compiledClassDirs },
                )
        }
    }
}
