import org.gradle.api.InvalidUserDataException
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test

/**
 * Gives these tests the repository's root as the system property `archsim.repoRoot`, and makes the
 * paths under it that they read, folders or files, their inputs (ADR-0123).
 *
 * The root is given relative to the tests' working directory, their module's folder (`..`), so
 * that the property is the same in every checkout (a worktree, CI's runner) and the build cache
 * answers for the same files anywhere. It is worked out from the working directory the task has
 * when this runs: a task that changes its working directory does so first. A test that hands the
 * root to another process makes it absolute first.
 *
 * The files are one tree from the root holding only the named paths, so each is keyed by its path
 * from the root: a change to one, or a file moved from one named folder to another, runs the tests
 * again instead of taking their result from the cache. They are declared on the task,
 * not through a class of this build's own, which Gradle would key by build-logic's classpath: a
 * change to build-logic leaves the test results cached.
 *
 * Every file a test reads through the root is named here, or a change to that file alone is
 * answered from the cache; a name the repository does not have fails the build. Tests whose
 * results are never reused (a measured run, the black-box suite) name none. The tree leaves out
 * what Gradle always leaves out of one (`.gitignore`, `.gitattributes`, anything under `.git/`):
 * a test that reads such a file has it as no input, though naming it passes.
 */
fun Test.readsFromTheRepository(vararg paths: String) {
    val repository = project.rootDir
    val missing = paths.filterNot { repository.resolve(it).exists() }
    if (missing.isNotEmpty()) {
        throw InvalidUserDataException("$path reads $missing from the repository, which has no such path")
    }
    systemProperty("archsim.repoRoot", repository.toRelativeString(workingDir))
    // a tree with no includes would be the whole repository, node_modules included
    if (paths.isNotEmpty()) {
        inputs.files(project.fileTree(repository) { include(paths.flatMap { listOf(it, "$it/**") }) })
            .withPropertyName("repositoryFiles")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .ignoreEmptyDirectories()
    }
}
