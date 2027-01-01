plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors = true }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation(kotlin("test-junit5"))
}

tasks.test { useJUnitPlatform() }

tasks.test {
    val data = rootProject.layout.projectDirectory.dir("../datos")
    systemProperty("dataFolder", data.asFile.absolutePath)
    inputs.files(fileTree(data) { include("app-captura/ingredients.tsv", "prueba-lectura/*.txt") }).withPropertyName("localLabels")
    val shared = rootProject.layout.projectDirectory.dir("../shared-tests")
    systemProperty("sharedTests", shared.asFile.absolutePath)
    inputs.dir(shared).withPropertyName("sharedTests")
}
