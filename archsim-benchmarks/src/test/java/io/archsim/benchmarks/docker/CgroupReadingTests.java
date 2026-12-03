package io.archsim.benchmarks.docker;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A container's cgroup v2 counters at one moment.
 */
class CgroupReadingTests {

	private static final long MIB = 1 << 20;

	// cpu.stat, memory.stat and memory.current, as one cat of the three prints them
	private static final String COUNTERS = """
			usage_usec 2500000
			user_usec 2000000
			system_usec 500000
			anon 104857600
			file 52428800
			active_file 20971520
			inactive_file 31457280
			shmem 0
			188743680
			""";

	@Test
	void of_theCounters_takesTheCpuTime() {
		CgroupReading reading = CgroupReading.of(10.0, COUNTERS);

		assertThat(reading.usageUsec()).isEqualTo(2_500_000L);
	}

	@Test
	void of_theCounters_takesTheAnonymousMemory() {
		CgroupReading reading = CgroupReading.of(10.0, COUNTERS);

		assertThat(reading.anon()).isEqualTo(100 * MIB);
	}

	// memory.current less inactive_file, as Kubernetes and cAdvisor count a working set
	@Test
	void of_theCounters_takesTheWorkingSetWithoutReclaimableCache() {
		CgroupReading reading = CgroupReading.of(10.0, COUNTERS);

		assertThat(reading.workingSet()).isEqualTo(188_743_680L - 31_457_280L);
	}

	// cpu.pressure, after the three: how long some or all of its tasks waited for a CPU
	@Test
	void of_theCpuPressure_takesTheTimeTasksWaitedForACpu() {
		CgroupReading reading = CgroupReading.of(10.0, COUNTERS + """
				some avg10=1.50 avg60=0.80 avg300=0.20 total=730000
				full avg10=0.10 avg60=0.05 avg300=0.01 total=41000
				""");

		assertThat(reading.cpuWaitUsec()).isEqualTo(730_000L);
		assertThat(reading.cpuStallUsec()).isEqualTo(41_000L);
	}

	// a kernel without pressure stall information has no cpu.pressure
	@Test
	void of_noCpuPressure_readsNoWait() {
		CgroupReading reading = CgroupReading.of(10.0, COUNTERS);

		assertThat(reading.cpuWaitUsec()).isNull();
	}

	@Test
	void of_noCounters_readsNothing() {
		CgroupReading reading = CgroupReading.of(1.0, "");

		assertThat(reading).isEqualTo(new CgroupReading(1.0, null, null, null, null, null));
	}

}
