plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors = true }
}

dependencies { testImplementation(kotlin("test-junit5")) }

tasks.test { useJUnitPlatform() }
