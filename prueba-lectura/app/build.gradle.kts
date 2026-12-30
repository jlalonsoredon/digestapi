import com.android.build.api.artifact.SingleArtifact

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.digestapi.readingtest"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.digestapi.readingtest"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        abortOnError = true
        warningsAsErrors = true
        // Avisan de versiones nuevas: fallarían sin que cambie nada en el proyecto.
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
    implementation(project(":scoring"))
    implementation("org.opencv:opencv:5.1.0")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.json:json:20261213")
    androidTestImplementation(kotlin("test-junit"))
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

/** Da a las pruebas la ruta del manifiesto final, con lo que añaden las bibliotecas. */
abstract class MergedManifestArgument : CommandLineArgumentProvider {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    override fun asArguments() = listOf("-DmergedManifest=${manifest.get().asFile.absolutePath}")
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val argument = objects.newInstance<MergedManifestArgument>()
        argument.manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        tasks.withType<Test>().configureEach { jvmArgumentProviders.add(argument) }
    }
}
