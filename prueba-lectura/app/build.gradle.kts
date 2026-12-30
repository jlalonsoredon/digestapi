import com.android.build.api.artifact.SingleArtifact

plugins { id("com.android.application") }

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
    testImplementation(kotlin("test-junit"))
    androidTestImplementation(kotlin("test-junit"))
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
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
