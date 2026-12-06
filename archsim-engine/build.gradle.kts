import java.time.Duration
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

// The engine: sizing, cost, the instant estimate, the design review, confidence, comparisons,
// exports, importers and calibration, over the design model, and the simulator. A plain Java
// library: no Spring, no JDBC (ADR-0012); its only HTTP client is the one Prometheus is queried with
// (ADR-0057). Stages 3 and 4 of the Java port; see README.md.
plugins {
    id("archsim.java-conventions")
    `java-library`
    // the comparison of a Java report with the frozen engine's, shared with archsim-cli's tests
    `java-test-fixtures`
}

dependencies {
    // the engine reads and writes the model's records (ADR-0012)
    api(project(":archsim-model"))
    // the importers read YAML as PyYAML reads it (ADR-0043)
    implementation(libs.snakeyaml)
    // calibrations query Prometheus over HTTP, pinned to the address checked (ADR-0046, ADR-0057)
    implementation(libs.httpclient5)

    // the golden-file reader (ADR-0028)
    testImplementation(testFixtures(project(":archsim-model")))
    testFixturesImplementation(testFixtures(project(":archsim-model")))
    testFixturesImplementation(libs.jspecify)
    testImplementation(libs.archunit)
    testImplementation(libs.jqwik)
}

// ArchSim's version, gradle.properties' `version`, written where ArchsimVersion reads it (ADR-0076)
tasks.processResources {
    val product = project.version.toString()
    inputs.property("version", product)
    filesMatching("io/archsim/engine/version/archsim.properties") {
        expand("version" to product)
    }
}

tasks.test {
    readsFromTheRepository(
        "parity/golden", // the frozen Python engine's golden files
        "examples", // the templates
        "gradle.properties", // ArchsimVersionTests: the version the build writes
        "benchmarks/results/kafka/run-11/measured.json", // KafkaMeasurementsTests: the sizing's run
        // GeneratedFileTests: the files the generate task writes (the breaking-point cases the web
        // app's analysis is held to among them), and the starter it analyzes
        "apps/web/src/test/fixtures/catalog.json",
        "apps/web/src/test/fixtures/analysis-starter.json",
        "apps/web/src/test/fixtures/sweep-cases.json",
        "apps/web/src/test/fixtures/upgrade-cases.json",
        "apps/web/src/data/landing-run.json",
        "docs/assumptions.md",
        "apps/web/src/test/fixtures/starter.json",
    )
    // the simulator's measured runs take minutes to hours: the parity and speed tasks run them
    useJUnitPlatform { excludeTags("parity", "speed") }
    // GeneratedFileTests checks what the generate task wrote, when both run
    mustRunAfter("generate")
}

// Writes the repository's files the engine generates (the web app's engine fixtures, the
// catalog, the starter's analysis, the breaking-point cases its sweep analysis is held to and
// the upgrade cases its editor is held to;
// the run its landing page states figures from, apps/web/src/data/landing-run.json; and
// docs/assumptions.md), which GeneratedFileTests holds the committed files to.
//
//   ./gradlew :archsim-engine:generate
tasks.register<JavaExec>("generate") {
    description = "Writes the repository's files the engine generates: the web app's engine fixtures, breaking-point and upgrade cases, its landing page's run and the assumptions page."
    group = LifecycleBasePlugin.BUILD_GROUP
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "io.archsim.engine.generated.GeneratedFile"
    systemProperty("archsim.repoRoot", rootDir.absolutePath)
}

// A measured run of the simulator, over the tests tagged with its name: never up to date (it
// says something about the simulator, not about these files), not under the coverage agent
// (it is timed), and -Parchsim.<tag>.* forwarded as system properties over its defaults.
fun Test.measuredRun(tag: String, defaults: Map<String, String>) {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags(tag) }
    outputs.upToDateWhen { false }
    // never reused, so it names none of the files it reads
    readsFromTheRepository()
    val forwarded = providers.gradlePropertiesPrefixedBy("archsim.$tag.")
    jvmArgumentProviders.add(
        CommandLineArgumentProvider { (defaults + forwarded.get()).map { (key, value) -> "-D$key=$value" } },
    )
    extensions.configure<JacocoTaskExtension> { isEnabled = false }
    maxHeapSize = "4g"
    testLogging { showStandardStreams = true }
}

// The Java simulator over the frozen engine's simulation baselines (parity/simulation/,
// ADR-0052), judged by the port plan's bar; it writes build/parity/simulation-parity.json.
// -Parchsim.parity.baselines=DIR judges another recording (a partial one, say), .out=DIR
// writes the report elsewhere (a relative one from the repository's root), .threads=N runs
// N at once and .only=TEMPLATE,... judges those templates alone.
//
//   ./gradlew :archsim-engine:parity -Parchsim.parity.threads=4 -Parchsim.parity.only=queueing-lab
tasks.register<Test>("parity") {
    description = "Simulates the frozen engine's simulation baselines in Java and judges them (hours)."
    measuredRun("parity", mapOf("archsim.parity.out" to layout.buildDirectory.dir("parity").get().asFile.absolutePath))
    timeout = Duration.ofHours(6)
}

// The Java simulator's speed on every template as shipped, timed as scripts/perf.py timed the
// frozen engine's (docs/performance.md); it writes build/parity/speed.json. .out=FILE writes
// it elsewhere (a relative one from the repository's root), .repeats=N times N runs (five)
// and .label=NAME names the run.
//
//   ./gradlew :archsim-engine:speed -Parchsim.speed.out=benchmarks/perf/java-port.json
tasks.register<Test>("speed") {
    description = "Times the Java simulator on every template, as scripts/perf.py timed the frozen engine."
    measuredRun("speed", mapOf("archsim.speed.out" to layout.buildDirectory.file("parity/speed.json").get().asFile.absolutePath))
    timeout = Duration.ofHours(1)
}
