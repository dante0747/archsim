package io.archsim.engine.imports;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.archsim.engine.imports.DiagramArrow.Direction;
import io.archsim.engine.imports.MermaidScanner.Node;
import io.archsim.engine.imports.MermaidScanner.Read;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One statement of a Mermaid flowchart, read whole or not at all.
 */
class MermaidScannerTests {

	@Test
	void read_eachShape_isItsOpeningAndClosing() {
		Read read = read("a[(Orders DB)] --> b([Cache]) --> c[[API]] --> d{{LB}} --> e>Queue] --> f(Stripe)");

		assertThat(read.nodes()).extracting(Node::shape)
			.containsExactly(MermaidShape.CYLINDER, MermaidShape.STADIUM, MermaidShape.SUBROUTINE, MermaidShape.HEXAGON,
					MermaidShape.ASYMMETRIC, MermaidShape.ROUNDED);
	}

	@Test
	void read_quotedTextWithBrackets_isTheTextInTheQuotes() {
		Read read = read("api[\"Orders API [v2]\"] --> db");

		assertThat(read.nodes().get(0).text()).isEqualTo("Orders API [v2]");
	}

	@Test
	void read_shapeData_namesTheShapeAndTheText() {
		Read read = read("db@{ shape: cyl, label: \"Orders DB\" }");

		assertThat(read.nodes()).containsExactly(new Node("db", "Orders DB", MermaidShape.CYLINDER));
	}

	@Test
	void read_textBetweenPipes_isTheArrowsLabel() {
		Read read = read("api -->|\"reads 300ms\"| db");

		assertThat(read.arrows()).containsExactly(new DiagramArrow("api", "db", "reads 300ms", Direction.FORWARD));
	}

	@Test
	void read_textInTheLink_isTheArrowsLabel() {
		Read read = read("api -- calls --> billing");

		assertThat(read.arrows()).containsExactly(new DiagramArrow("api", "billing", "calls", Direction.FORWARD));
	}

	@Test
	void read_dottedAndThickLinksWithText_areArrows() {
		Read read = read("a -. async .-> b == sync ==> c");

		assertThat(read.arrows()).extracting(DiagramArrow::label).containsExactly("async", "sync");
	}

	@Test
	void read_linksWithoutSpaces_areArrows() {
		Read read = read("a-->b-.->c==>d");

		assertThat(read.arrows()).extracting((arrow) -> arrow.from() + arrow.to()).containsExactly("ab", "bc", "cd");
	}

	@Test
	void read_eachKindOfEnd_isItsDirection() {
		Read read = read("a --- b <--> c --o d --x e");

		assertThat(read.arrows()).extracting(DiagramArrow::direction)
			.containsExactly(Direction.NONE, Direction.BOTH, Direction.FORWARD, Direction.FORWARD);
	}

	@Test
	void read_invisibleLink_drawsNoArrow() {
		Read read = read("a ~~~ b");

		assertThat(read.arrows()).isEmpty();
	}

	@Test
	void read_linkIdAndClass_areSkipped() {
		Read read = read("a:::hot e1@--> b");

		assertThat(read.arrows()).extracting((arrow) -> arrow.from() + arrow.to()).containsExactly("ab");
	}

	@Test
	void read_idWithDashes_isOneId() {
		Read read = read("web-api-->orders-db");

		assertThat(read.nodes()).extracting(Node::id).containsExactly("web-api", "orders-db");
	}

	@Test
	void read_aLinkToNothing_isNotRead() {
		assertThat(MermaidScanner.read("a -->")).isEmpty();
	}

	@Test
	void read_anUnclosedShape_isNotRead() {
		assertThat(MermaidScanner.read("a[Orders --> b")).isEmpty();
	}

	@Test
	void read_linkTextLongerThan200Characters_isNoLinksText() {
		Read read = read("a -- " + "x".repeat(250) + " --> b");

		assertThat(read.arrows()).allMatch((arrow) -> arrow.label().length() <= 200);
	}

	@Test
	void read_aNodesTextLongerThan1000Characters_isNotRead() {
		assertThat(MermaidScanner.read("a[" + "x".repeat(1500) + "]")).isEmpty();
	}

	@Test
	void read_aNodesTextOf1000Characters_isRead() {
		Read read = read("a[" + "x".repeat(1000) + "]");

		assertThat(read.nodes().get(0).text()).hasSize(1000);
	}

	private static Read read(String statement) {
		return MermaidScanner.read(statement).orElseThrow();
	}

	@Test
	void split_semicolonsOutsideTextAndBrackets_endStatements() {
		List<String> statements = MermaidText.split("a[\"x; y\"] --> b; b -->|p;q| c ;");

		assertThat(statements).containsExactly("a[\"x; y\"] --> b", "b -->|p;q| c");
	}

}
