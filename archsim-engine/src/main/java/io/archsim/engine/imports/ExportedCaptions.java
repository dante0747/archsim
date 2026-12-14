package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The boxes of ArchSim's own Mermaid export, read back as it wrote them
 * ({@code MermaidExport}): the shape is the kind of part, and the caption is the part's
 * name, its technology unless the name says it, and its replicas or autoscaling range, or
 * a database's shards and read replicas, separated by {@code " · "}.
 */
final class ExportedCaptions {

	private static final String SEPARATOR = " · ";

	/** The words a caption states a size in, and the settings each sets. */
	private static final List<SizeWords> SIZES = List.of(
			new SizeWords("×(\\d{1,9})", (found, settings) -> settings.put("replicas", number(found, 1))),
			new SizeWords("(\\d{1,9})–(\\d{1,9}) replicas",
					(found, settings) -> settings.put("autoscaling", true)
						.put("minReplicas", number(found, 1))
						.put("maxReplicas", number(found, 2))),
			new SizeWords("(\\d{1,9}) shards", (found, settings) -> settings.put("shards", number(found, 1))),
			new SizeWords("\\+(\\d{1,9}) replicas",
					(found, settings) -> settings.put("readReplicas", number(found, 1))),
			new SizeWords("serverless", (found, settings) -> settings.put("platform", "serverless")));

	private ExportedCaptions() {
	}

	/**
	 * A box of ArchSim's export.
	 * @param id its id
	 * @param caption its caption, entities decoded
	 * @param shape its shape
	 * @return the box, with the settings its caption states
	 */
	static DiagramBox box(String id, String caption, MermaidShape shape) {
		String[] words = caption.split(Pattern.quote(SEPARATOR), -1);
		ObjectNode settings = JsonNodeFactory.instance.objectNode();
		List<String> technology = new ArrayList<>();
		for (int i = 1; i < words.length; i++) {
			if (!readSize(words[i], settings)) {
				technology.add(words[i]);
			}
		}
		return new DiagramBox(id, words[0], String.join(" ", technology), shape.exported(), false, "", settings);
	}

	/**
	 * Reads a word of a caption that states a size.
	 * @param word the word
	 * @param settings the part's settings, which it is set in
	 * @return whether the word states a size
	 */
	private static boolean readSize(String word, ObjectNode settings) {
		for (SizeWords size : SIZES) {
			Matcher found = size.pattern().matcher(word);
			if (found.matches()) {
				size.setting().accept(found, settings);
				return true;
			}
		}
		return false;
	}

	private static int number(Matcher found, int group) {
		return Integer.parseInt(found.group(group));
	}

	/**
	 * Words that state a size, and what they set.
	 *
	 * @param pattern the words
	 * @param setting sets what they state
	 */
	private record SizeWords(Pattern pattern, BiConsumer<Matcher, ObjectNode> setting) {

		SizeWords(String pattern, BiConsumer<Matcher, ObjectNode> setting) {
			this(Pattern.compile(pattern), setting);
		}

	}

}
