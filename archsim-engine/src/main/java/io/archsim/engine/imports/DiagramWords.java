package io.archsim.engine.imports;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The words an architecture diagram's boxes say what they are with (ADR-0140), from
 * {@code diagram-words.json}: technologies by their names and common products, words that
 * name a technology only for a part whose type is known, kinds of part, roles that make a
 * box naming infrastructure a service that uses it, the words of a serverless service,
 * and what is not on the request path. A word is found whole, in any case unless it is
 * listed as exact; in each list the first term a text holds wins.
 */
final class DiagramWords {

	private static final Vocabulary WORDS = read();

	private DiagramWords() {
	}

	/**
	 * The first technology a text names.
	 * @param text the text
	 * @param types the part types it may be of
	 * @return the technology, its type and the words that name it; empty for none
	 */
	static Optional<Found> technology(String text, Predicate<String> types) {
		return first(WORDS.technologies(), text, types);
	}

	/**
	 * The first technology a text names for a part of a known type, with the words that
	 * name one only for such a part.
	 * @param text the text
	 * @param types the part's type, or the types it may be of
	 * @return the technology and the words that name it; empty for none
	 */
	static Optional<Found> technologyOf(String text, Predicate<String> types) {
		return first(WORDS.technologies(), text, types).or(() -> first(WORDS.qualifiers(), text, types));
	}

	/**
	 * The first kind of part a text says.
	 * @param text the text
	 * @return the kind (its type, no technology) and the words that say it; empty for
	 * none
	 */
	static Optional<Found> kind(String text) {
		return first(WORDS.kinds(), text, (type) -> true);
	}

	/**
	 * The first role a text gives its box, outside the words that name a technology or a
	 * kind ({@code app} in {@code Mobile app} is none, {@code backend} in
	 * {@code Mobile app backend} is).
	 * @param text the text
	 * @return the role's word; empty for none
	 */
	static Optional<Found> role(String text) {
		return roles(text).findFirst();
	}

	/**
	 * The roles a text gives its box, outside the words that name a technology or a kind.
	 * @param text the text
	 * @return the roles' words, in order
	 */
	static Stream<Found> roles(String text) {
		List<Found> named = Stream.of(WORDS.technologies(), WORDS.qualifiers(), WORDS.kinds())
			.flatMap(List::stream)
			.flatMap((term) -> all(term, text))
			.toList();
		return all(WORDS.roles(), text).filter((role) -> named.stream().noneMatch((words) -> words.holds(role)));
	}

	/**
	 * The words that make a service serverless.
	 * @param text the text
	 * @return the words; empty for none
	 */
	static Optional<Found> serverless(String text) {
		return all(WORDS.serverless(), text).findFirst();
	}

	/**
	 * What a text says is not on the request path.
	 * @param text the text
	 * @return what it is (its {@code type} says, such as {@code monitoring}) and the
	 * words; empty when it is not that
	 */
	static Optional<Found> offPath(String text) {
		return first(WORDS.offPath(), text, (what) -> true);
	}

	/**
	 * The terms that name a technology, for checking each against its part type.
	 * @return the technologies' terms and the qualifiers'
	 */
	static List<Term> technologies() {
		return Stream.concat(WORDS.technologies().stream(), WORDS.qualifiers().stream()).toList();
	}

	private static Optional<Found> first(List<Term> terms, String text, Predicate<String> types) {
		return terms.stream().filter((term) -> types.test(term.type())).flatMap((term) -> all(term, text)).findFirst();
	}

	// every place a term's words are in a text, in order
	private static Stream<Found> all(Term term, String text) {
		return term.pattern()
			.matcher(text)
			.results()
			.map((found) -> new Found(term, found.group(), found.start(), found.end()));
	}

	private static Vocabulary read() {
		try (InputStream words = Objects.requireNonNull(DiagramWords.class.getResourceAsStream("diagram-words.json"),
				"diagram-words.json")) {
			JsonNode vocabulary = JsonMapper.builder().build().readTree(words);
			return new Vocabulary(terms(vocabulary.path("technologies"), "type"),
					terms(vocabulary.path("qualifiers"), "type"), terms(vocabulary.path("kinds"), "type"),
					new Term("service", null, pattern(vocabulary.path("roles"), List.of())),
					new Term("service", null, pattern(vocabulary.path("serverless"), List.of())),
					terms(vocabulary.path("offPath"), "what"));
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static List<Term> terms(JsonNode list, String typeField) {
		return list.valueStream()
			.map((term) -> new Term(term.path(typeField).stringValue(), term.path("technology").stringValue(null),
					pattern(term.path("words"),
							term.path("exactWords").valueStream().map(JsonNode::stringValue).toList())))
			.toList();
	}

	/**
	 * The pattern that finds words whole: listed ones in any case, exact ones as written.
	 * @param words the words, in any case
	 * @param exactWords the words that count only as written
	 * @return the pattern
	 */
	private static Pattern pattern(JsonNode words, List<String> exactWords) {
		List<String> alternatives = new ArrayList<>();
		words.valueStream()
			.map((word) -> "(?iu:" + Pattern.quote(word.stringValue().toLowerCase(Locale.ROOT)) + ")")
			.forEach(alternatives::add);
		exactWords.stream().map(Pattern::quote).forEach(alternatives::add);
		return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + String.join("|", alternatives) + ")(?![\\p{L}\\p{N}])");
	}

	/**
	 * A term: the part type its words say, the technology they name, and the words.
	 *
	 * @param type the part type, or for what is not on the request path, what it is
	 * @param technology the technology; {@code null} for a kind of part alone
	 * @param pattern its words
	 */
	record Term(String type, @Nullable String technology, Pattern pattern) {

	}

	/**
	 * A term a text holds, and where.
	 *
	 * @param term the term
	 * @param words the words as the text writes them
	 * @param start where they start
	 * @param end where they end
	 */
	record Found(Term term, String words, int start, int end) {

		String type() {
			return this.term.type();
		}

		@Nullable String technology() {
			return this.term.technology();
		}

		/**
		 * Whether these words hold others found in the same text.
		 * @param other the others
		 * @return {@code true} when the others lie within these
		 */
		boolean holds(Found other) {
			return this.start <= other.start && other.end <= this.end;
		}

	}

	/**
	 * The vocabulary, list by list.
	 *
	 * @param technologies the terms that make a box their part
	 * @param qualifiers the terms that name a technology only for a part of known type
	 * @param kinds the terms that say a part's type
	 * @param roles the words that make a box naming infrastructure a service
	 * @param serverless the words of a serverless service
	 * @param offPath the terms of what is not on the request path, by what it is
	 */
	private record Vocabulary(List<Term> technologies, List<Term> qualifiers, List<Term> kinds, Term roles,
			Term serverless, List<Term> offPath) {

	}

}
