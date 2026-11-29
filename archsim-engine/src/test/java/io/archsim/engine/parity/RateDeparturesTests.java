package io.archsim.engine.parity;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * A cost line listed as departing from the frozen engine's in its rate at the base load
 * must depart in that rate, and in nothing else a rate does not set. The lines are an
 * e-mail API's, at $1,000 a million calls; Python's bills 52.9 calls a second.
 */
class RateDeparturesTests {

	private static final String PYTHONS = "52.9 calls/s at the base load";

	private static final String JAVAS = "45.6 calls/s at the base load";

	private static final double SECONDS_A_MONTH = 2_628_000;

	private static final double PRICE = 1000;

	private static final JsonNode PYTHON = line(PYTHONS, 52.9, PRICE);

	@Test
	void check_aLineThatDepartsInItsRate_passes() {
		assertThatCode(() -> RateDepartures.check(line(JAVAS, 45.6, PRICE), PYTHON, false)).doesNotThrowAnyException();
	}

	@Test
	void check_aLineThatDepartsBeyondItsRate_fails() {
		JsonNode java = line(JAVAS, 45.6, 1200);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> RateDepartures.check(java, PYTHON, false))
			.withMessageContaining("beyond its rate");
	}

	@Test
	void check_aLineWhoseBasisAndQuantitiesArePythons_leavesTheList() {
		JsonNode java = line(PYTHONS, 52.9, PRICE);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> RateDepartures.check(java, PYTHON, false))
			.withMessageContaining("leaves the list");
	}

	@Test
	void check_anUnpricedLineWhoseBasisIsPythons_leavesTheList() {
		JsonNode java = unpriced(PYTHONS);

		assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> RateDepartures.check(java, PYTHON, true))
			.withMessageContaining("leaves the list");
	}

	@Test
	void check_anUnpricedLineThatDepartsInItsBasis_passes() {
		assertThatCode(() -> RateDepartures.check(unpriced(JAVAS), PYTHON, true)).doesNotThrowAnyException();
	}

	// the API's line at a rate and a price a million calls
	private static JsonNode line(String basis, double callsPerSecond, double price) {
		double calls = callsPerSecond * SECONDS_A_MONTH;
		ObjectNode line = header(basis, calls / 1e6 * price, price, "design");
		line.putArray("items")
			.addObject()
			.put("what", "calls")
			.put("quantity", calls)
			.put("unitPrice", price)
			.put("monthly", calls / 1e6 * price)
			.put("text", basis);
		return line;
	}

	// the API's line without a price, which the Java leaves without items (ADR-0081)
	private static JsonNode unpriced(String basis) {
		return header(basis, 0.0, null, null);
	}

	private static ObjectNode header(String basis, double monthly, @Nullable Double price, @Nullable String source) {
		ObjectNode line = JsonNodeFactory.instance.objectNode()
			.put("id", "email")
			.put("label", "Email provider")
			.put("type", "external_api")
			.put("basis", basis)
			.put("monthly", monthly);
		line.put("unitPrice", price);
		line.put("priceSource", source);
		return line;
	}

}
