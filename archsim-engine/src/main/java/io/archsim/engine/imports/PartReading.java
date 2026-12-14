package io.archsim.engine.imports;

import org.jspecify.annotations.Nullable;

/**
 * What a box of a diagram is taken for, and why: a part of a type and technology, or
 * nothing on the request path.
 *
 * @param type the part's type; {@code null} for a box left out
 * @param technology the part's technology; {@code null} for its type's default
 * @param why why, in words for the report
 * @param serverless the words that make a service serverless; empty for none
 */
record PartReading(@Nullable String type, @Nullable String technology, String why, String serverless) {

	/**
	 * A part.
	 * @param type its type
	 * @param technology its technology; {@code null} for its type's default
	 * @param why why
	 * @return the reading
	 */
	static PartReading part(String type, @Nullable String technology, String why) {
		return new PartReading(type, technology, why, "");
	}

	/**
	 * A box left out.
	 * @param why why
	 * @return the reading
	 */
	static PartReading leftOut(String why) {
		return new PartReading(null, null, why, "");
	}

	/**
	 * The same part, run serverless.
	 * @param words the words that say so
	 * @return the reading
	 */
	PartReading runningServerless(String words) {
		return new PartReading(this.type, this.technology, this.why, words);
	}

}
