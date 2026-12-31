plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors = true }
}

dependencies { testImplementation(kotlin("test-junit5")) }

tasks.test { useJUnitPlatform() }

tasks.test {
    val data = rootProject.layout.projectDirectory.dir("../datos")
    systemProperty("dataFolder", data.asFile.absolutePath)
    inputs.files(fileTree(data) { include("app-captura/ingredients.tsv", "prueba-lectura/*.txt") }).withPropertyName("localLabels")
}
