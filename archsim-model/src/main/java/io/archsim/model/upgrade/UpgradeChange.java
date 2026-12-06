package io.archsim.model.upgrade;

import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A value an upgrade step changed in a document, and what it says about it (ADR-0139).
 *
 * @param nodeId the part whose setting changed; {@code null} for the design's own
 * @param scenarioId the scenario whose override changed; {@code null} for the part's or
 * the design's setting itself
 * @param setting the setting, as the document names it
 * @param message what changed and why, in a sentence
 */
public record UpgradeChange(@Nullable String nodeId, @Nullable String scenarioId, String setting, String message) {

	/** The key of the changes in an answer about a design. */
	private static final String UPGRADES = "upgrades";

	private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

	public UpgradeChange {
		Objects.requireNonNull(setting, "setting");
		Objects.requireNonNull(message, "message");
	}

	/**
	 * The change as the API, the MCP server and the web app read it.
	 * @return {@code {nodeId, scenarioId, setting, message}}, a {@code null} written out
	 */
	public ObjectNode toJson() {
		ObjectNode json = NODES.objectNode();
		json.put("nodeId", this.nodeId);
		json.put("scenarioId", this.scenarioId);
		json.put("setting", this.setting);
		json.put("message", this.message);
		return json;
	}

	/**
	 * Changes as the API, the MCP server and the web app read them.
	 * @param changes the changes, in order
	 * @return each one's {@link #toJson()}, in order
	 */
	public static ArrayNode toJson(List<UpgradeChange> changes) {
		ArrayNode json = NODES.arrayNode();
		changes.forEach((change) -> json.add(change.toJson()));
		return json;
	}

	/**
	 * Changes as {@link #toJson(List)} wrote them, read back: a queued run keeps them so.
	 * @param written the changes' JSON
	 * @return the changes, in order; none for a missing node
	 * @throws IllegalArgumentException when a change has no setting or no message, which
	 * {@link #toJson(List)} never writes
	 */
	public static List<UpgradeChange> readAll(JsonNode written) {
		return written.valueStream()
			.map((change) -> new UpgradeChange(change.path("nodeId").stringValue(null),
					change.path("scenarioId").stringValue(null), required(change, "setting"),
					required(change, "message")))
			.toList();
	}

	// a text a written change always has
	private static String required(JsonNode change, String key) {
		JsonNode value = change.path(key);
		if (!value.isString()) {
			throw new IllegalArgumentException("an upgrade change without a " + key + ": " + change);
		}
		return value.stringValue();
	}

	/**
	 * An answer about a design with what upgrading it changed, as the API and the MCP
	 * server give it: {@code upgrades}, left out when nothing changed, so an answer about
	 * a current design is as it was.
	 * @param answer the answer, to which the changes are added
	 * @param changes what upgrading the design changed
	 * @return the answer
	 */
	public static ObjectNode noted(ObjectNode answer, List<UpgradeChange> changes) {
		if (!changes.isEmpty()) {
			answer.set(UPGRADES, toJson(changes));
		}
		return answer;
	}

}
