import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.room3")
}

android {
    namespace = "com.digestapi.capture"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.digestapi.capture"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // La dirección del servidor no está en el repositorio. Sin ella, la app funciona y no envía.
        val local = Properties().apply { rootProject.file("local.properties").takeIf(File::exists)?.inputStream()?.use(::load) }
        buildConfigField("String", "SERVER_URL", "\"${local.getProperty("server.url", "")}\"")
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    // Las pruebas de migración crean las bases antiguas con su esquema guardado.
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
    buildFeatures {
        compose = true
        buildConfig = true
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

room3 { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(project(":domain"))
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-compose:1.7.0")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("androidx.room3:room3-runtime:3.0.3")
    implementation("androidx.sqlite:sqlite-bundled:2.7.1")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("androidx.work:work-runtime:2.12.0")
    ksp("androidx.room3:room3-compiler:3.0.3")
    testImplementation(kotlin("test-junit"))
    androidTestImplementation(kotlin("test-junit"))
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.work:work-testing:2.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    kspAndroidTest("androidx.room3:room3-compiler:3.0.3")
}

/** Añade a la app la tabla de ingredientes, que no está en el repositorio. */
abstract class IngredientTableAsset : DefaultTask() {
    @get:Internal
    abstract val table: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    val existing get() = table.asFile.map { listOf(it).filter(File::exists) }

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun copy() {
        val source = table.get().asFile
        if (!source.exists()) {
            throw GradleException(
                "Falta la tabla de ingredientes en $source. Créala con: " +
                    "node scripts/export-ingredients.mjs RUTA/ingredient-catalog.db",
            )
        }
        source.copyTo(assets.file("ingredients.tsv").get().asFile, overwrite = true)
    }
}

/** Da a las pruebas la ruta del manifiesto final, con lo que añaden las bibliotecas. */
abstract class MergedManifestArgument : CommandLineArgumentProvider {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    override fun asArguments() = listOf("-DmergedManifest=${manifest.get().asFile.absolutePath}")
}

val ingredientTableAsset = tasks.register<IngredientTableAsset>("ingredientTableAsset") {
    table = rootProject.layout.projectDirectory.file("../datos/app-captura/ingredients.tsv")
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(ingredientTableAsset, IngredientTableAsset::assets) }
    onVariants(selector().withBuildType("debug")) { variant ->
        val argument = objects.newInstance<MergedManifestArgument>()
        argument.manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        tasks.withType<Test>().configureEach { jvmArgumentProviders.add(argument) }
    }
}
