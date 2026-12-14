package io.archsim.engine.imports;

import java.util.List;

/**
 * An imported design's parts and links, as the import tests compare them.
 */
final class ImportedDesigns {

	private ImportedDesigns() {
	}

	/**
	 * The parts of a design.
	 * @param imported the design
	 * @return each part's id, type and label, separated by spaces
	 */
	static List<String> parts(ImportedDesign imported) {
		return imported.document()
			.at("/architecture/nodes")
			.valueStream()
			.map((node) -> node.path("id").stringValue() + " " + node.path("type").stringValue() + " "
					+ node.path("label").stringValue())
			.toList();
	}

	/**
	 * The links of a design.
	 * @param imported the design
	 * @return each link as {@code source->target}
	 */
	static List<String> links(ImportedDesign imported) {
		return imported.document()
			.at("/architecture/edges")
			.valueStream()
			.map((edge) -> edge.path("source").stringValue() + "->" + edge.path("target").stringValue())
			.toList();
	}

}
