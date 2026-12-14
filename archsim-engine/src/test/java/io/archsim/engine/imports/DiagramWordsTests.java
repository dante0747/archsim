package io.archsim.engine.imports;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.imports.DiagramWords.Term;
import io.archsim.model.DesignDocuments;
import io.archsim.model.component.standard.StandardComponents;
import io.archsim.model.issue.Issue;
import io.archsim.model.pricing.PriceSnapshots;
import io.archsim.model.validation.DocumentValidator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The vocabulary of diagrams' boxes against the model: each technology a term names is
 * one its part type takes.
 */
class DiagramWordsTests {

	private static final DocumentValidator VALIDATOR = new DocumentValidator(StandardComponents.registry(),
			PriceSnapshots.shipped());

	@TestFactory
	Stream<DynamicTest> technologies_eachTerm_namesATechnologyItsTypeTakes() {
		return DiagramWords.technologies()
			.stream()
			.filter((term) -> term.technology() != null)
			.map((term) -> DynamicTest.dynamicTest(term.type() + " " + term.technology(), () -> validates(term)));
	}

	// a design of one part of the term's type and technology validates, its technology
	// being one the type takes
	private static void validates(Term term) {
		ObjectNode document = JsonNodeFactory.instance.objectNode().put("schemaVersion", "1.7");
		document.putObject("metadata").put("name", "words");
		ObjectNode part = document.putObject("architecture").putArray("nodes").addObject();
		part.put("id", "part").put("type", term.type()).put("label", "Part");
		part.putObject("config").put("technology", term.technology());

		List<Issue> issues = VALIDATOR.validate(DesignDocuments.load(document)).issues();

		assertThat(issues).filteredOn((issue) -> issue.code().equals("node.config_invalid"))
			.extracting(Issue::path)
			.doesNotContain("technology");
	}

}
