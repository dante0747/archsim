// The repository's tooling (ADR-0072): the commit messages' check, CI's changed parts and the
// release's check, which use the JDK alone so that the hook and the workflows run them from source
// with Java's source launcher, and the price refresh, which Gradle runs from the repository's root.
// See README.md.
//
//   ./gradlew :archsim-tools:run --args="prices aws --region us-east-1"
plugins {
    id("archsim.java-conventions")
    application
}

dependencies {
    // the price refresh rounds, reads and writes JSON as scripts/prices did in Python
    implementation(project(":archsim-engine"))
    implementation(libs.picocli)
    // the workflows' tests read the workflows, and the archsim-check action's test the step it
    // runs from action.yml
    testImplementation(libs.snakeyaml)
}

application {
    mainClass = "io.archsim.tools.Tools"
    applicationName = "archsim-tools"
}

// the refresh writes among archsim-model's snapshots and caches its downloads in .cache/, both
// from the repository's root, as scripts/prices did
tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

tasks.test {
    // RulesTests also checks that every path a rule names exists, and runs through the folders the
    // tests' lists name, which depends on the whole tree: a path deleted elsewhere is caught on the
    // next full run
    readsFromTheRepository(
        ".githooks/commit-msg", // CommitMsgHookTests runs the hook
        ".github/workflows/ci.yml", // RulesTests, and CiWorkflowTests, which runs its result check
        // RulesTests: the files the web app's tests and each module's tests read, as they list them,
        // in the modules the build includes
        "apps/web/src/test/repository-reads.txt",
        "settings.gradle.kts",
        "archsim-model/build.gradle.kts",
        "archsim-engine/build.gradle.kts",
        "archsim-app/build.gradle.kts",
        "archsim-api-tests/build.gradle.kts",
        "archsim-cli/build.gradle.kts",
        "archsim-mcp/build.gradle.kts",
        "archsim-benchmarks/build.gradle.kts",
        "archsim-tools/build.gradle.kts",
        ".github/workflows/release.yml", // ReleaseWorkflowTests, which runs its CI check
        ".github/actions/archsim-check", // ArchsimCheckActionTests runs the action's step
        // ReleaseWorkflowTests: the version, and the images both compose files run at it
        "gradle.properties",
        "docker-compose.yml",
        "deploy/compose.yaml",
        // ShippedSnapshotTests writes it again
        "archsim-model/src/main/resources/io/archsim/model/pricing/snapshots/aws-us-east-1-2026-10-28.json",
    )
}
