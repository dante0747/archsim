package io.archsim.engine.report;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * One link of the design in a run's report.
 *
 * @param id the link's id
 * @param callRps the calls per second it carried; {@code null} when the report does not
 * say
 * @param attemptsTotal the calls it made over the whole run, warm-up and drain included,
 * retries too; {@code null} when the report does not say
 * @param timeseries its figures per time bucket, by name, such as {@code callRps}; a
 * series has a gap ({@code null}) where a bucket measured nothing
 */
public record ReportEdge(String id, @Nullable Double callRps, @Nullable Long attemptsTotal,
		Map<String, List<@Nullable Double>> timeseries) {

	/**
	 * Checks that the link has its id, and copies its series.
	 */
	public ReportEdge {
		Objects.requireNonNull(id, "a report's link has its id");
		timeseries = ReportJson.seriesByName(timeseries);
	}

	/**
	 * A time series of the link.
	 * @param name such as {@code callRps}
	 * @return its values; none when the link has no such series
	 */
	public List<@Nullable Double> series(String name) {
		return this.timeseries.getOrDefault(name, List.of());
	}

}
