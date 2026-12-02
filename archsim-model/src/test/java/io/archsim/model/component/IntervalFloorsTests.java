package io.archsim.model.component;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.model.codec.BindingError;
import io.archsim.model.codec.BindingException;
import io.archsim.model.codec.Location;
import io.archsim.model.codec.RecordCodec;
import io.archsim.model.component.cache.CacheConfig;
import io.archsim.model.component.kubernetes.ClusterConfig;
import io.archsim.model.component.service.ServiceConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * The loops a part runs on a period, an autoscaler's evaluations, a cluster autoscaler's
 * scans and a cache's snapshots, run at most ten times a simulated second (ADR-0121): a
 * shorter interval is refused when the part is read, and a tenth of a second is taken.
 */
class IntervalFloorsTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	static Stream<Arguments> periodicLoops() {
		return Stream.of(Arguments.of(ServiceConfig.class, "scaleIntervalS", "{\"autoscaling\": true}"),
				Arguments.of(ClusterConfig.class, "scanIntervalS", "{\"clusterAutoscaler\": true}"),
				Arguments.of(CacheConfig.class, "snapshotIntervalS", "{\"persistence\": \"rdb\"}"));
	}

	@ParameterizedTest(name = "{1}")
	@MethodSource("periodicLoops")
	void read_anIntervalUnderATenthOfASecond_isRefused(Class<? extends Record> configType, String interval,
			String settings) {
		BindingException refused = catchThrowableOfType(BindingException.class,
				() -> RecordCodec.read(withInterval(settings, interval, 0.05), configType));

		assertThat(refused.errors()).contains(new BindingError("greater_than_equal", new Location(List.of(interval)),
				"Input should be greater than or equal to 0.1"));
	}

	@ParameterizedTest(name = "{1}")
	@MethodSource("periodicLoops")
	void read_anIntervalOfATenthOfASecond_isTaken(Class<? extends Record> configType, String interval,
			String settings) {
		assertThatNoException().isThrownBy(() -> RecordCodec.read(withInterval(settings, interval, 0.1), configType));
	}

	// a part's settings with one of its intervals set
	private static ObjectNode withInterval(String settings, String interval, double seconds) {
		return ((ObjectNode) JSON.readTree(settings)).put(interval, seconds);
	}

}
