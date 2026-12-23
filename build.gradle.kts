buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.ksp.gradle.plugin)
    }
}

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

tasks.register("test") {
    group = "verification"
    description = "Runs JVM unit tests in all modules and writes merged coverage."
    dependsOn(":app:test", ":domain:test")
    finalizedBy("jacocoTestReport")
}

tasks.register<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoTestReport") {
    group = "verification"
    description = "Generates the merged JaCoCo XML report consumed by check-coverage.mjs."
    dependsOn(":app:testDebugUnitTest", ":domain:test")
    reports {
        xml.required.set(true)
        html.required.set(false)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml"))
    }
    classDirectories.setFrom(
        fileTree("$rootDir/app/build/intermediates/classes/debug/transformDebugClassesWithAsm") {
            exclude("**/R.class", "**/R$*.class", "**/BuildConfig.*")
            exclude("**/*_GeneratedInjector.class", "**/Hilt_*.class")
        },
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
