package io.archsim.engine.imports;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text of a Mermaid node as a person reads it: Mermaid's entities ({@code #quot;})
 * and HTML's decoded, markdown and icons left out, and split into lines at line breaks.
 */
final class MermaidLabels {

	private static final Pattern LINE_BREAK = Pattern.compile("<br\\s*/?>|\\\\n|\\n", Pattern.CASE_INSENSITIVE);

	private static final Pattern TAG = Pattern.compile("</?[A-Za-z][^<>]{0,200}>");

	private static final Pattern ICON = Pattern.compile("\\bfa[kb]?:fa-[\\w-]+");

	private static final Pattern MARKDOWN = Pattern.compile("\\*\\*|__|`");

	private static final Pattern NUMBERED_ENTITY = Pattern.compile("[#&]#?(\\d{1,7});");

	private static final Map<String, String> NAMED_ENTITIES = Map.of("quot", "\"", "amp", "&", "lt", "<", "gt", ">",
			"nbsp", " ", "apos", "'");

	private static final Pattern NAMED_ENTITY = Pattern.compile("[#&](quot|amp|lt|gt|nbsp|apos);");

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private MermaidLabels() {
	}

	/**
	 * A node's text, line by line.
	 * @param text the text as the chart writes it
	 * @return its lines that hold words, each with its spaces collapsed
	 */
	static List<String> lines(String text) {
		String plain = MARKDOWN.matcher(ICON.matcher(text).replaceAll("")).replaceAll("");
		return Arrays.stream(LINE_BREAK.split(plain, -1))
			.map((line) -> decoded(TAG.matcher(line).replaceAll(" ")))
			.map((line) -> SPACES.matcher(line).replaceAll(" ").strip())
			.filter((line) -> !line.isEmpty())
			.toList();
	}

	/**
	 * Text with Mermaid's and HTML's entities decoded.
	 * @param text the text
	 * @return the text
	 */
	static String decoded(String text) {
		Matcher named = NAMED_ENTITY.matcher(text);
		String decoded = named.replaceAll((entity) -> Matcher.quoteReplacement(NAMED_ENTITIES.get(entity.group(1))));
		return NUMBERED_ENTITY.matcher(decoded).replaceAll((entity) -> Matcher.quoteReplacement(character(entity)));
	}

	// the character an entity numbers, or the entity as written when no character has its
	// number
	private static String character(MatchResult entity) {
		int codePoint = Integer.parseInt(entity.group(1));
		return Character.isValidCodePoint(codePoint) ? Character.toString(codePoint) : entity.group();
	}

}
