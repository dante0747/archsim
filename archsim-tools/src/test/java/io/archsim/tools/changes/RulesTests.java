package io.archsim.tools.changes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Which CI jobs a change needs: the jobs that read its files, every job for CI itself,
 * the templates and a path no rule names, none for what only people read.
 */
class RulesTests {

	private static final Path ROOT = Path.of(System.getProperty("archsim.repoRoot", ".."));

	/** The files outside apps/web that the web app's tests read, list or check. */
	private static final String WEB_TESTS_READ = "apps/web/src/test/repository-reads.txt";

	/** The tools' build file, which names what these tests read. */
	private static final String TOOLS_BUILD = "archsim-tools/build.gradle.kts";

	private static final String READS_FROM_THE_REPOSITORY = "readsFromTheRepository";

	private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");

	@ParameterizedTest
	@CsvFileSource(resources = "changes.csv", delimiter = '|')
	void jobs_aChange_runsTheJobsThatReadItsFiles(String files, String jobs) {
		List<ChangedFile> changed = words(files).stream().map((path) -> new ChangedFile(path, false)).toList();

		assertThat(ids(Rules.jobs(changed))).isEqualTo(Set.copyOf(words(jobs)));
	}

	// the website's build fails on a link to a file that no longer exists, wherever it is
	@Test
	void neededBy_aDeletedFileNoJobReads_runsTheWebsite() {
		assertThat(Rules.neededBy(new ChangedFile("CONTRIBUTING.md", true))).containsExactly(Job.SITE);
	}

	@Test
	void neededBy_aDeletedFileAJobReads_runsThatJobAndTheWebsite() {
		ChangedFile deleted = new ChangedFile("archsim-mcp/src/main/java/io/archsim/mcp/McpTools.java", true);

		assertThat(Rules.neededBy(deleted)).containsExactlyInAnyOrder(Job.JAVA, Job.SITE);
	}

	@Test
	void jobs_noFiles_isNone() {
		assertThat(Rules.jobs(List.of())).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(
			strings = { ".github/workflows/ci.yml", "archsim-tools/src/main/java/io/archsim/tools/changes/Rules.java",
					"examples/cache-aside-starter.json", "docker-compose.yml", "a-folder-no-rule-names/file.txt" })
	void jobs_ciItselfTheExamplesOrAPathNoRuleNames_isEveryJob(String path) {
		assertThat(Rules.jobs(List.of(new ChangedFile(path, false)))).isEqualTo(Rules.EVERY);
	}

	// the release's CI check takes the version commit's run on main for a full one
	// (ADR-0122): between them, the files a version commit changes need every job
	@Test
	void jobs_theVersionCommitsFiles_isEveryJob() {
		List<ChangedFile> versionCommit = Stream
			.of("gradle.properties", "apps/web/package.json", "apps/web/package-lock.json", "docker-compose.yml",
					"deploy/compose.yaml", "CHANGELOG.md")
			.map((path) -> new ChangedFile(path, false))
			.toList();

		assertThat(Rules.jobs(versionCommit)).isEqualTo(Rules.EVERY);
	}

	@Test
	void standard_everyPathARuleNames_exists() throws IOException {
		List<String> missing = new ArrayList<>();
		for (Rule rule : Rules.STANDARD) {
			if (!exists(rule.path())) {
				missing.add(rule.path());
			}
		}
		assertThat(missing).isEmpty();
	}

	@Test
	void standard_noRule_isHiddenBehindAnEarlierOne() {
		List<Rule> rules = Rules.STANDARD;

		assertThat(IntStream.range(0, rules.size())
			.boxed()
			.flatMap((later) -> rules.subList(0, later)
				.stream()
				.filter((earlier) -> earlier.covers(rules.get(later).path()))
				.map((earlier) -> earlier.path() + " hides " + rules.get(later).path())))
			.isEmpty();
	}

	// a web test touches no file outside apps/web but those its list names, which
	// apps/web/src/test/repository-reads.ts holds it to (ADR-0124)
	@ParameterizedTest
	@MethodSource("filesTheWebTestsRead")
	void neededBy_aFileTheWebTestsRead_runsWeb(List<String> files) {
		assertThat(files).isNotEmpty()
			.allSatisfy((file) -> assertThat(Rules.neededBy(new ChangedFile(file, false))).contains(Job.WEB));
	}

	// a module's build file names each file its tests read (ADR-0123)
	@ParameterizedTest
	@MethodSource("filesTheJavaTestsRead")
	void neededBy_aFileTheJavaTestsRead_runsJava(List<String> files) {
		assertThat(files).isNotEmpty()
			.allSatisfy((file) -> assertThat(Rules.neededBy(new ChangedFile(file, false))).contains(Job.JAVA));
	}

	// the test above could not see what a name that is not a string literal holds
	@Test
	void literalsIn_aCallGivenMoreThanStringLiterals_fails() {
		String script = "tasks.test {\n    readsFromTheRepository(\"examples\", keptResults) // the runs\n}\n";

		assertThatIllegalStateException()
			.isThrownBy(() -> literalsIn("archsim-model/build.gradle.kts", READS_FROM_THE_REPOSITORY, script))
			.withMessage("archsim-model/build.gradle.kts: readsFromTheRepository is given more than string literals: "
					+ "keptResults");
	}

	@Test
	void literalsIn_callsWithSeveralLiteralsOrIndented_giveThemAll() {
		String settings = "include(\"archsim-a\", \"archsim-b\")\nif (true) {\n    include(\"archsim-c\")\n}\n";

		assertThat(literalsIn("settings.gradle.kts", "include", settings)).containsExactly("archsim-a", "archsim-b",
				"archsim-c");
	}

	@Test
	void literalsIn_includeBuild_isNotAnInclude() {
		assertThat(literalsIn("settings.gradle.kts", "include", "includeBuild(\"build-logic\")\n")).isEmpty();
	}

	// what these tests read must be an input of the tools' tests: a change to it alone
	// would be answered from the build cache otherwise
	@Test
	void readsFromTheRepository_ofTheToolsTests_namesWhatRulesTestsReads() throws IOException {
		List<String> read = new ArrayList<>(List.of(".github/workflows/ci.yml", "settings.gradle.kts", WEB_TESTS_READ));
		modules().forEach((module) -> read.add(module + "/build.gradle.kts"));

		assertThat(literalsIn(TOOLS_BUILD, READS_FROM_THE_REPOSITORY, Files.readString(ROOT.resolve(TOOLS_BUILD))))
			.containsAll(read);
	}

	// each job a `changes` output gates is one this declares, and one ci.yml reads
	@Test
	void standard_eachJob_isGatedOnItsOutputInCi() throws IOException {
		String workflow = Files.readString(ROOT.resolve(".github/workflows/ci.yml"));
		Set<String> gated = matches(Pattern.compile("needs\\.changes\\.outputs\\.(\\w+) == 'true'"), workflow, 1);
		Set<String> declared = matches(
				Pattern.compile("(?m)^\\s+(\\w+): \\$\\{\\{ steps\\.jobs\\.outputs\\.(\\w+) \\}\\}"), workflow, 2);

		assertThat(gated).isEqualTo(ids(Rules.EVERY));
		assertThat(declared).isEqualTo(ids(Rules.EVERY));
	}

	// each path the web tests' list names, with the files it holds
	static List<Named<List<String>>> filesTheWebTestsRead() throws IOException {
		List<Named<List<String>>> listed = new ArrayList<>();
		for (String line : Files.readAllLines(ROOT.resolve(WEB_TESTS_READ))) {
			String path = line.replaceFirst("#.*", "").strip();
			if (!path.isEmpty()) {
				listed.add(Named.of(path, filesUnder(path)));
			}
		}
		return listed;
	}

	// each path the build file of a module the build includes names in
	// readsFromTheRepository, as "module: path", with the files it holds
	static List<Named<List<String>>> filesTheJavaTestsRead() throws IOException {
		List<Named<List<String>>> named = new ArrayList<>();
		for (String module : modules()) {
			String build = module + "/build.gradle.kts";
			for (String path : literalsIn(build, READS_FROM_THE_REPOSITORY, Files.readString(ROOT.resolve(build)))) {
				named.add(Named.of(module + ": " + path, filesUnder(path)));
			}
		}
		return named;
	}

	// the modules settings.gradle.kts includes
	private static List<String> modules() throws IOException {
		return literalsIn("settings.gradle.kts", "include", Files.readString(ROOT.resolve("settings.gradle.kts")));
	}

	// the string literals given to each call of a function a script makes, its comments
	// left out; anything else in a call fails, since this could not see what it names
	private static List<String> literalsIn(String file, String function, String script) {
		List<String> literals = new ArrayList<>();
		Pattern call = Pattern.compile("\\b" + function + "\\(([^)]*)\\)");
		for (MatchResult arguments : call.matcher(script.replaceAll("//[^\\n]*", "")).results().toList()) {
			String rest = QUOTED.matcher(arguments.group(1)).replaceAll("").replaceAll("[,\\s]", "");
			if (!rest.isEmpty()) {
				throw new IllegalStateException(
						file + ": " + function + " is given more than string literals: " + rest);
			}
			QUOTED.matcher(arguments.group(1)).results().forEach((quoted) -> literals.add(quoted.group(1)));
		}
		return literals;
	}

	// a file, or every file in a folder, by its path from the repository's root
	private static List<String> filesUnder(String path) throws IOException {
		Path start = ROOT.resolve(path);
		if (!Files.isDirectory(start)) {
			return List.of(path);
		}
		try (Stream<Path> files = Files.walk(start)) {
			return files.filter(Files::isRegularFile)
				.map((file) -> ROOT.relativize(file).toString().replace('\\', '/'))
				.sorted()
				.toList();
		}
	}

	// the words of a column, none for an empty one
	private static List<String> words(String column) {
		return (column == null || column.isBlank()) ? List.of() : List.of(column.strip().split(" +"));
	}

	private static Set<String> ids(Set<Job> jobs) {
		return jobs.stream().map(Job::id).collect(Collectors.toSet());
	}

	private static Set<String> matches(Pattern pattern, String text, int group) {
		Matcher matcher = pattern.matcher(text);
		return matcher.results().map((match) -> match.group(group)).collect(Collectors.toSet());
	}

	// a rule's path names a file or a folder, or its pattern some path in the repository
	private static boolean exists(String path) throws IOException {
		if (!path.contains("*")) {
			return Files.exists(ROOT.resolve(path.endsWith("/") ? path.substring(0, path.length() - 1) : path));
		}
		Rule rule = new Rule(path, Set.of());
		Path folder = ROOT.resolve(path.substring(0, path.lastIndexOf('/')));
		try (Stream<Path> files = Files.list(folder)) {
			return files.map((file) -> ROOT.relativize(file).toString().replace('\\', '/')).anyMatch(rule::covers);
		}
	}

}
