package io.archsim.engine.imports;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A code block of a markdown file, as a diagram in an RFC is written: read line by line,
 * from the line after its opening fence to a closing fence of the same mark at least as
 * long, or to the end of the file.
 *
 * @param info the opening fence's info string, such as {@code mermaid}; empty for none
 * @param text the block's lines, each ending in a line feed
 */
record MarkdownBlock(String info, String text) {

	private static final Pattern OPENING = Pattern.compile("(?<fence>`{3,}|~{3,})\\s*(?<info>.*)");

	/**
	 * A markdown file's code blocks.
	 * @param markdown the file
	 * @return its blocks, in order; none for a text that holds none
	 */
	static List<MarkdownBlock> of(String markdown) {
		List<MarkdownBlock> blocks = new ArrayList<>();
		String fence = "";
		String info = "";
		StringBuilder block = new StringBuilder();
		for (String line : markdown.split("\\R", -1)) {
			String stripped = line.strip();
			Matcher opening = OPENING.matcher(stripped);
			if (fence.isEmpty() && opening.matches()) {
				fence = opening.group("fence");
				info = opening.group("info").strip();
				block.setLength(0);
			}
			else if (!fence.isEmpty() && closes(stripped, fence)) {
				blocks.add(new MarkdownBlock(info, block.toString()));
				fence = "";
			}
			else if (!fence.isEmpty()) {
				block.append(line).append('\n');
			}
		}
		if (!fence.isEmpty()) {
			blocks.add(new MarkdownBlock(info, block.toString()));
		}
		return blocks;
	}

	/**
	 * Whether the block is in a language.
	 * @param language the language, such as {@code mermaid}
	 * @return {@code true} when its info string starts with that word
	 */
	boolean isLanguage(String language) {
		return this.info.equals(language) || this.info.startsWith(language + " ");
	}

	private static boolean closes(String line, String fence) {
		char mark = fence.charAt(0);
		return line.length() >= fence.length() && line.chars().allMatch((character) -> character == mark);
	}

}
