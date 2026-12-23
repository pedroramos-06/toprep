plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.spotless) apply false
}

apply(plugin = "com.diffplug.spotless")
apply(plugin = "jacoco")

configure<org.gradle.testing.jacoco.plugins.JacocoPluginExtension> {
    toolVersion = libs.versions.jacoco.get()
}

tasks.register("test") {
    group = "verification"
    description = "Runs JVM unit tests in all modules and writes merged coverage."
    dependsOn(":app:test", ":domain:test")
    finalizedBy("verifyCoverageReport")
}

tasks.register<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoTestReport") {
    group = "verification"
    description = "Generates the merged JaCoCo XML report consumed by check-coverage.mjs."
    dependsOn(":app:jacocoTestReport", ":domain:test")
    reports {
        xml.required.set(true)
        html.required.set(false)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml"))
    }
    val appReport = project(":app").tasks.named<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoTestReport")
    classDirectories.setFrom(
        appReport.get().classDirectories,
        fileTree("$rootDir/domain/build/classes/kotlin/main") {
            include("**/*.class")
        },
    )
    sourceDirectories.setFrom(files("$rootDir/app/src/main/java", "$rootDir/domain/src/main/kotlin"))
    executionData.setFrom(
        fileTree(rootDir) {
            include("app/build/jacoco/*.exec")
            include("domain/build/jacoco/*.exec")
        },
    )
}

tasks.register("verifyCoverageReport") {
    group = "verification"
    description = "Verifies the merged JaCoCo report covers app and domain and no hardcoded AGP classes path returned."
    dependsOn("jacocoTestReport")
    val reportFile = layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml")
    val gradleScripts =
        fileTree(rootDir) {
            include("*.gradle.kts", "*/build.gradle.kts", "*/*.gradle.kts")
            exclude("**/build/**")
        }
    inputs.file(reportFile)
    inputs.files(gradleScripts)
    doLast {
        val xml = reportFile.get().asFile.readText()
        val requiredSources =
            listOf(
                "MainActivity.kt",
                "TopRepApplication.kt",
                "Effects.kt",
                "MergeOutcome.kt",
                "RecordVersion.kt",
                "SyncRecord.kt",
                "SyncStateMachine.kt",
            )
        val missingSources = requiredSources.filterNot { xml.contains("<sourcefile name=\"$it\"") }
        val requiredClasses =
            listOf(
                "app/toprep/MainActivity",
                "app/toprep/TopRepApplication",
                "app/toprep/domain/sync/LocalRecord",
                "app/toprep/domain/sync/MergeOutcome",
                "app/toprep/domain/sync/RecordVersion",
                "app/toprep/domain/sync/SyncRecord",
                "app/toprep/domain/sync/SyncStateMachineKt",
            )
        val classPattern = Regex("<class name=\"([^\"]+)\"")
        val presentClasses = classPattern.findAll(xml).map { it.groupValues[1] }.toSet()
        val missingClasses = requiredClasses.filterNot { it in presentClasses }
        val generatedPrefixes = listOf("app/toprep/Hilt_", "app/toprep/Dagger")
        val forbiddenGenerated =
            presentClasses.filter { name ->
                name.contains("HiltComponents") || generatedPrefixes.any { name.startsWith(it) }
            }
        val forbiddenGradlePath = "transformDebugClasses" + "WithAsm"
        val offendingScripts =
            gradleScripts.files
                .filter { it.readText().contains(forbiddenGradlePath) }
                .map { it.relativeTo(rootDir).path }
        val problems = mutableListOf<String>()
        if (missingSources.isNotEmpty()) problems += "missing sources: $missingSources"
        if (missingClasses.isNotEmpty()) problems += "missing classes: $missingClasses"
        if (forbiddenGenerated.isNotEmpty()) problems += "generated Hilt classes leaked: $forbiddenGenerated"
        if (offendingScripts.isNotEmpty()) problems += "hardcoded AGP classes path in: $offendingScripts"
        if (problems.isNotEmpty()) {
            throw GradleException("verifyCoverageReport: " + problems.joinToString("; "))
        }
    }
}

configure<com.diffplug.gradle.spotless.SpotlessExtension> {
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
            .setEditorConfigPath("$rootDir/.editorconfig")
    }
}

subprojects {
    apply(plugin = "com.diffplug.spotless")

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        kotlin {
            target("src/**/*.kt")
            ktlint(libs.versions.ktlint.get())
                .setEditorConfigPath("$rootDir/.editorconfig")
        }
        kotlinGradle {
            target("*.gradle.kts")
            ktlint(libs.versions.ktlint.get())
                .setEditorConfigPath("$rootDir/.editorconfig")
        }
    }
}
