package io.archsim.benchmarks.judgement;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.benchmarks.JsonText;
import io.archsim.benchmarks.RepositoryLayout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * ADR-0126's rules on the committed development checks (the host machine's refit,
 * ADR-0095, against the cost law without a host machine, on the 56 runs both counted),
 * and the calibration's consistency on a results folder of one kept run whose builds the
 * test sets.
 */
class JudgeTests {

	private static final Path RESULTS = RepositoryLayout.current().results();

	private static final String AT = "2026-11-01T00:00:00Z";

	private static final ObjectNode CONSISTENT = (ObjectNode) JsonText.read("{\"checks\": {\"consistent\": true}}");

	// the worked example the ADR, the tracker and the pages quote
	@Test
	void judge_theHostMachinesRefit_isTheWorkedExample() {
		Judgement judgement = Judge.of(RESULTS).judge("1.6.0-law", "1.6.0-law-host-refit", List.of("bottleneck"));

		assertThat(judgement.lines()).containsExactly(
				"runs: 56 paired; 9 disturbed and 0 under one label only, left out",
				"knee: 24 improved, 26 worsened, 6 ties (within 0.02); sign test p = 0.444 worse, 0.664 better; "
						+ "median absolute error 16.5% to 16.6%",
				"cores: 1 newly passing, 15 newly failing; McNemar p = 0.000259 worse, 1 better",
				"shape: 0 newly passing, 4 newly failing; McNemar p = 0.0625 worse, 1 better",
				"bottleneck: 10 newly passing, 3 newly failing; McNemar p = 0.989 worse, 0.0461 better",
				"calibration: not judged (judge --calibration)", "targets: bottleneck",
				"verdict: regresses (cores): it does not merge as it is; the calibration's consistency was not judged");
	}

	@Test
	void judge_aLabelWithNoChecks_isRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> Judge.of(RESULTS).judge("1.6.0-law", "9.9.9", List.of()))
			.withMessageContaining("no development checks of '9.9.9'");
	}

	@Test
	void requireJudgeable_theCalibrationAsATargetWithoutItsCheck_isRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> Judge.of(RESULTS)
				.requireJudgeable("1.6.0-law", "1.6.0-law-host-refit", List.of(Judge.CALIBRATION)))
			.withMessageContaining("needs --calibration");
	}

	// the committed calibration checks are engine 1.6.4's, the two labels engine 1.6.0's
	@Test
	void requireJudgeable_committedCalibrationChecksOfAnotherBuild_areRefused() {
		Judge judge = Judge.of(RESULTS).withCalibration((run) -> Optional.of(CONSISTENT), "a build");

		assertThatIllegalArgumentException()
			.isThrownBy(() -> judge.requireJudgeable("1.6.0-law", "1.6.0-law-host-refit", List.of()))
			.withMessageContaining("not by 1.6.0-law's build");
	}

	@Test
	void judge_twoLabelsWithNoRunInCommon_areRefused(@TempDir Path results) throws IOException {
		check(results, "1.0.0", "2026-11-01T00:00:00Z", "x");
		check(results, "1.0.1", "2026-11-02T00:00:00Z", "y");

		assertThatIllegalArgumentException().isThrownBy(() -> Judge.of(results).judge("1.0.0", "1.0.1", List.of()))
			.withMessage("no counted kept run that both 1.0.0 and 1.0.1 re-simulated");
	}

	// inconsistent by the committed check, consistent by this engine's, the later label's
	@Test
	void judge_theLabelsOwnBuilds_judgeTheCalibration(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.1", AT, "y");

		Judgement judgement = Judge.of(results)
			.withCalibration((run) -> Optional.of(CONSISTENT), "y")
			.judge("1.0.0", "1.0.1", List.of(Judge.CALIBRATION));

		assertThat(judgement.checks()).filteredOn((check) -> check.check().equals(Judge.CALIBRATION))
			.singleElement()
			.satisfies((calibration) -> assertThat(calibration.newlyPassing()).isEqualTo(1));
		assertThat(judgement.lines()).doesNotContain("calibration: not judged (judge --calibration)");
	}

	@Test
	void judge_anEngineThatMakesNoCalibrationCheck_passesNone(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.1", AT, "y");

		Judgement judgement = Judge.of(results)
			.withCalibration((run) -> Optional.empty(), "y")
			.judge("1.0.0", "1.0.1", List.of());

		assertThat(judgement.checks()).filteredOn((check) -> check.check().equals(Judge.CALIBRATION))
			.singleElement()
			.satisfies((calibration) -> assertThat(calibration.newlyPassing()).isZero());
	}

	@Test
	void requireJudgeable_theLaterLabelsBuildRunning_acceptsTheCalibration(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.1", AT, "y");
		Judge judge = Judge.of(results).withCalibration((run) -> Optional.of(CONSISTENT), "y");

		assertThatNoException().isThrownBy(() -> judge.requireJudgeable("1.0.0", "1.0.1", List.of()));
	}

	@Test
	void requireJudgeable_anotherBuildRunning_isRefused(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.1", AT, "y");
		Judge judge = Judge.of(results).withCalibration((run) -> Optional.of(CONSISTENT), "z");

		assertThatIllegalArgumentException().isThrownBy(() -> judge.requireJudgeable("1.0.0", "1.0.1", List.of()))
			.withMessageContaining("is not 1.0.1's");
	}

	@Test
	void requireJudgeable_aLabelWhoseChecksNameTwoBuilds_isRefused(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.0", "2026-11-02T00:00:00Z", "w");
		check(results, "1.0.1", AT, "y");
		Judge judge = Judge.of(results).withCalibration((run) -> Optional.of(CONSISTENT), "y");

		assertThatIllegalArgumentException().isThrownBy(() -> judge.requireJudgeable("1.0.0", "1.0.1", List.of()))
			.withMessageContaining("1.0.0's checks name 2 builds");
	}

	// an engine run from folders of classes names no build: nothing ties it to a label
	@Test
	void requireJudgeable_anUnknownBuildRunning_isRefused(@TempDir Path results) throws IOException {
		keptRun(results, "x");
		check(results, "1.0.0", AT, "x");
		check(results, "1.0.1", AT, "y");
		Judge judge = Judge.of(results).withCalibration((run) -> Optional.of(CONSISTENT), "");

		assertThatIllegalArgumentException().isThrownBy(() -> judge.requireJudgeable("1.0.0", "1.0.1", List.of()))
			.withMessageContaining("cannot tell which build");
	}

	// pg-mixed's one kept run, calibrated at AT, its committed calibration check
	// inconsistent
	private static void keptRun(Path results, String committedBuild) throws IOException {
		Path run = Files.createDirectories(results.resolve("pg-mixed"));
		Files.writeString(run.resolve("measured.json"), "{}");
		Files.writeString(run.resolve("calibration.json"), "{\"at\": \"" + AT + "\"}");
		Files.writeString(run.resolve("calibration-check.json"),
				"{\"checks\": {\"consistent\": false}, \"provenance\": {\"javaBuild\": \"" + committedBuild + "\"}}");
	}

	// a label's check of pg-mixed's run calibrated at a time, by a build
	private static void check(Path results, String label, String calibratedAt, String build) throws IOException {
		Path folder = Files.createDirectories(results.resolve("dev").resolve(label).resolve("pg-mixed"));
		Files.writeString(folder.resolve(calibratedAt.replace(':', '-') + ".json"), """
				{"engineVersion": "%s", "experiment": "pg-mixed", "calibratedAt": "%s",
				 "provenance": {"javaBuild": "%s"},
				 "comparison": {"experiment": "pg-mixed", "kneeError": 0.1,
				  "measuredKnee": {"kneeRps": null, "bound": "above"},
				  "predictedKnee": {"kneeRps": null, "bound": "above"}, "rows": []}}""".formatted(label, calibratedAt,
				build));
	}

}
