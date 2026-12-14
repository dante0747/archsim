package io.archsim.engine.imports;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The text of a Mermaid node as a person reads it.
 */
class MermaidLabelsTests {

	@Test
	void lines_lineBreaks_splitTheText() {
		assertThat(MermaidLabels.lines("Orders DB<br/>PostgreSQL<BR>16")).containsExactly("Orders DB", "PostgreSQL",
				"16");
	}

	@Test
	void lines_mermaidAndHtmlEntities_areDecoded() {
		assertThat(MermaidLabels.lines("#quot;Shop#quot; &amp; cart #9829;")).containsExactly("\"Shop\" & cart ♥");
	}

	@Test
	void lines_anEntityNumberingNoCharacter_isKeptAsWritten() {
		assertThat(MermaidLabels.lines("x #9999999;")).containsExactly("x #9999999;");
	}

	@Test
	void lines_iconsMarkdownAndTags_areLeftOut() {
		assertThat(MermaidLabels.lines("fa:fa-database **Orders** <i>DB</i>")).containsExactly("Orders DB");
	}

	@Test
	void lines_aTagLongerThan200Characters_isText() {
		String notATag = "<b" + "x".repeat(250) + ">";

		assertThat(MermaidLabels.lines(notATag + "API")).containsExactly(notATag + "API");
	}

}
