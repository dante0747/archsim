package io.archsim.benchmarks.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.archsim.benchmarks.RepositoryLayout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class DevChecksPageTests {

	private static final Path RESULTS = RepositoryLayout.current().results();

	@Test
	void text_theCommittedChecks_listEachRunWithEachEnginesKnee() {
		String page = DevChecksPage.text(RESULTS);

		assertThat(page)
			.contains("| pg-hot-row | `pg-hot-row/run-5/` | 2026-10-30T10:32:56Z | yes | 814 | yes | 519 (-36%) |");
	}

	// its check, made while it was the latest, names the experiment's own folder
	@Test
	void text_aRunArchivedSinceItsCheck_namesTheFolderItIsKeptIn() {
		String page = DevChecksPage.text(RESULTS);

		assertThat(page).contains("| cache-ttl | `cache-ttl/run-3/` | 2026-11-04T06:11:13Z |")
			.doesNotContain("| cache-ttl | `cache-ttl/` | 2026-11-04T06:11:13Z |");
	}

	// the folder it once had may hold another run by now, so the page names none
	@Test
	void text_aCheckOfARunNoLongerKept_isRefused(@TempDir Path results) throws IOException {
		Path folder = Files.createDirectories(results.resolve("dev/0.16.0-java/cache-ttl"));
		Files.copy(RESULTS.resolve("dev/0.16.0-java/cache-ttl/2026-11-04T06-11-13Z.json"),
				folder.resolve("2026-11-04T06-11-13Z.json"));

		assertThatIllegalStateException().isThrownBy(() -> DevChecksPage.text(results))
			.withMessage("no kept run of cache-ttl calibrated at 2026-11-04T06:11:13Z");
	}

	// listed, but left out of the medians: 19 of the 26 count
	@Test
	void text_aDisturbedRun_isListedButNotCounted() {
		String page = DevChecksPage.text(RESULTS);

		assertThat(page).contains("| `pg-mixed/run-6/` | 2026-10-30T21:30:44Z | yes | 1,089 | no: disturbed |")
			.contains(
					"Engine 0.14.0: median absolute knee error 20% over the latest run it checked of each experiment, "
							+ "24% over all 19 counted runs.");
	}

	// the v6 campaign's runs, checked with engine 0.16.0 only
	@Test
	void text_theFrozenEngine_hasItsMedianError() {
		String page = DevChecksPage.text(RESULTS);

		assertThat(page)
			.contains("Engine 0.16.0: median absolute knee error 15% over the latest run it checked of each "
					+ "experiment, 19% over all 31 counted runs.");
	}

	// the host machine is the designs' default since ADR-0095, not a switch to name
	@Test
	void text_anEngineOnAHostMachine_saysHowTheMachineWasFitted() {
		String page = DevChecksPage.text(RESULTS);

		assertThat(page).contains("- Engine 1.6.0-law-host-refit ran the designs on a host machine: contention check "
				+ "2026-11-20T17:00:31Z: 4 physical cores of 8 threads");
	}

	@Test
	void text_noChecks_saysSo(@TempDir Path empty) {
		assertThat(DevChecksPage.text(empty)).contains("_No development checks yet._");
	}

}
