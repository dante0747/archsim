package io.archsim.engine.parity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where a check's text departs from the frozen engine's in its breaking point (ADR-0119),
 * and how it is compared with it all the same. The Java's knee is interpolated between
 * the load grid's steps, Python's was the heaviest step within the objectives. The
 * breaking point in a check's headline, and the breaking point's row of its table, are
 * read as Python's once each is the same as Python's but for the loads it writes (and the
 * change between them, which follows from them), each of the Java's written from Python's
 * up to the grid's step above it, at the precision it is written to.
 * {@link KneeDepartures} reads a check's JSON the same way.
 */
public final class KneeTextDepartures {

	private static final String LINE_END = "\n";

	/** How a check's table starts the breaking point's row. */
	private static final String TABLE_ROW = "| Breaking point |";

	/** A load a check's text writes: whole, or in thousands to a decimal. */
	private static final Pattern LOAD = Pattern.compile("([0-9][0-9,]*(?:\\.[0-9])?)(k?) req/s");

	/** A change a check's table writes, as a percentage. */
	private static final Pattern CHANGE = Pattern.compile("[+-][0-9][0-9,]*%");

	/** The breaking point's part of a check's headline. */
	private static final Pattern BREAKING_POINT = Pattern.compile("breaking point (drops|rises) from [^;]+");

	/** The step of the load grid a check's comment names. */
	private static final Pattern GRID_STEP = Pattern.compile("in steps of " + LOAD.pattern());

	/** A load written in thousands is this many requests a second. */
	private static final double THOUSAND = 1000;

	/** The unit of a load written in thousands to a decimal. */
	private static final double A_TENTH_OF_A_THOUSAND = 100;

	private KneeTextDepartures() {
	}

	/**
	 * A check's text, read as Python's where its breaking point departs, at the step of
	 * the load grid Python's text names ({@link #gridStep}).
	 * @param java the Java's text
	 * @param python Python's
	 * @return the Java's text, its breaking point's lines Python's where they depart so
	 */
	public static String asRecorded(String java, String python) {
		return asRecorded(java, python, gridStep(python));
	}

	/**
	 * A check's text, read as Python's where its breaking point departs: the breaking
	 * point in its headline, and the breaking point's row of its table.
	 * @param java the Java's text
	 * @param python Python's
	 * @param step the step of the load grid the knees were read from, in requests per
	 * second
	 * @return the Java's text, those lines Python's where they depart so
	 */
	public static String asRecorded(String java, String python, double step) {
		String[] javas = java.split(LINE_END, -1);
		String[] pythons = python.split(LINE_END, -1);
		if (javas.length != pythons.length) {
			return java;
		}
		for (int i = 0; i < javas.length; i++) {
			boolean rows = javas[i].startsWith(TABLE_ROW) && pythons[i].startsWith(TABLE_ROW);
			if (rows && loadsInTheStepAbove(javas[i], pythons[i], step)) {
				javas[i] = pythons[i];
			}
			else if (BREAKING_POINT.matcher(javas[i]).find()) {
				javas[i] = headlineAsRecorded(javas[i], pythons[i], step);
			}
		}
		return String.join(LINE_END, javas);
	}

	/**
	 * A check's headline, read as Python's where its breaking point departs.
	 * @param java the Java's headline
	 * @param python Python's
	 * @param step the step of the load grid the knees were read from
	 * @return Python's headline where the two differ in the breaking point's loads alone,
	 * each in the grid's step above Python's; else the Java's
	 */
	public static String headlineAsRecorded(String java, String python, double step) {
		Matcher pythons = BREAKING_POINT.matcher(python);
		Matcher javas = BREAKING_POINT.matcher(java);
		if (!pythons.find() || !javas.find() || !loadsInTheStepAbove(javas.group(), pythons.group(), step)) {
			return java;
		}
		String read = java.substring(0, javas.start()) + pythons.group() + java.substring(javas.end());
		return read.equals(python) ? python : java;
	}

	/**
	 * The step of the load grid a check's comment names ({@code in steps of 80 req/s}),
	 * the coarsest where it names several.
	 * @param text a command's text, such as a check's comment
	 * @return the step, in requests per second; 0 where the text names none
	 */
	public static double gridStep(String text) {
		double step = 0;
		Matcher named = GRID_STEP.matcher(text);
		while (named.find()) {
			step = Math.max(step, load(named));
		}
		return step;
	}

	// whether two texts are the same but for the loads they write (and a change, which
	// follows from them), each of the Java's from Python's up to the grid's step above it
	private static boolean loadsInTheStepAbove(String java, String python, double step) {
		if (!masked(java).equals(masked(python))) {
			return false;
		}
		Matcher javas = LOAD.matcher(java);
		Matcher pythons = LOAD.matcher(python);
		while (javas.find() && pythons.find()) {
			if (!writtenInTheStepAbove(javas, pythons, step)) {
				return false;
			}
		}
		return true;
	}

	// whether a load the Java writes lies from Python's up to the grid's step above
	// it, as both are written: rounded, whole or in thousands to a decimal, so a
	// written unit wider
	private static boolean writtenInTheStepAbove(Matcher java, Matcher python, double step) {
		double javas = load(java);
		double pythons = load(python);
		double unit = (java.group(2).isEmpty() && python.group(2).isEmpty()) ? 1 : A_TENTH_OF_A_THOUSAND;
		return javas >= pythons && javas <= pythons + step + unit;
	}

	// a text without the loads and changes it writes
	private static String masked(String text) {
		return CHANGE.matcher(LOAD.matcher(text).replaceAll("req/s")).replaceAll("%");
	}

	private static double load(Matcher load) {
		double written = Double.parseDouble(load.group(1).replace(",", ""));
		return load.group(2).isEmpty() ? written : written * THOUSAND;
	}

}
