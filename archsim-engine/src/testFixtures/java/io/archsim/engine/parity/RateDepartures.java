package io.archsim.engine.parity;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.parity.JsonDiff;

/**
 * The check of a cost line listed as departing from the frozen engine's in its rate at
 * the base load: it departs in that rate, and in nothing else a rate does not set.
 */
final class RateDepartures {

	private static final String BASIS = "basis";

	private static final String MONTHLY = "monthly";

	private static final String ITEMS = "items";

	private static final String QUANTITY = "quantity";

	private static final String UNIT_PRICE = "unitPrice";

	private RateDepartures() {
	}

	/**
	 * Checks a line listed as departing in its rate.
	 * @param javaLine the Java's line
	 * @param pythonLine Python's line
	 * @param priced whether its price departs too (ADR-0081), so its price fields are
	 * left out, and its items where one of the lines is not priced at all
	 * @throws AssertionError when the line's basis and quantities are Python's (its basis
	 * alone where one of the lines has no items), so it leaves the list, or it departs in
	 * more than its rate and its price
	 */
	static void check(JsonNode javaLine, JsonNode pythonLine, boolean priced) {
		String id = javaLine.path("id").stringValue("");
		boolean bothItemized = javaLine.has(ITEMS) && pythonLine.has(ITEMS);
		boolean sameCount = !bothItemized || sameQuantities(javaLine, pythonLine);
		if (javaLine.path(BASIS).equals(pythonLine.path(BASIS)) && sameCount) {
			throw new AssertionError(id + ": listed as departing in its rate, but its basis and quantities are "
					+ "Python's, so it leaves the list");
		}
		boolean itemized = !priced || bothItemized;
		List<String> differences = JsonDiff.differences(withoutRate(pythonLine, priced, itemized),
				withoutRate(javaLine, priced, itemized));
		if (!differences.isEmpty()) {
			throw new AssertionError(id + ": the Java's line departs from Python's beyond its rate: " + differences);
		}
	}

	// whether two lines' items count the same quantities, each within the tolerance
	private static boolean sameQuantities(JsonNode javaLine, JsonNode pythonLine) {
		List<Double> javas = quantities(javaLine);
		List<Double> pythons = quantities(pythonLine);
		if (javas.size() != pythons.size()) {
			return false;
		}
		for (int i = 0; i < javas.size(); i++) {
			if (!JsonDiff.close(javas.get(i), pythons.get(i))) {
				return false;
			}
		}
		return true;
	}

	// each item's quantity, in order
	private static List<Double> quantities(JsonNode line) {
		List<Double> quantities = new ArrayList<>();
		line.path(ITEMS).forEach((item) -> quantities.add(item.path(QUANTITY).asDouble(0.0)));
		return quantities;
	}

	// a line without what its rate sets: its basis and month, and its items' quantities,
	// texts and months; without its price fields too where its price departs, and its
	// items where they are not both itemized
	private static JsonNode withoutRate(JsonNode line, boolean priced, boolean itemized) {
		ObjectNode rest = (ObjectNode) line.deepCopy();
		rest.remove(List.of(BASIS, MONTHLY));
		if (priced) {
			rest.remove(List.of(UNIT_PRICE, "priceSource"));
		}
		if (!itemized) {
			rest.remove(ITEMS);
		}
		for (JsonNode item : rest.path(ITEMS)) {
			((ObjectNode) item).remove(List.of(QUANTITY, "text", MONTHLY));
			if (priced) {
				((ObjectNode) item).remove(UNIT_PRICE);
			}
		}
		return rest;
	}

}
