package io.archsim.engine.kernel;

/**
 * An event that happens after a delay. It is scheduled when it is made, whether or not
 * anything waits for it.
 */
public final class Timeout extends Event {

	Timeout(Simulation simulation, double delay) {
		super(simulation);
		requireNumber(delay);
		if (delay < 0) {
			throw new IllegalArgumentException("Negative delay " + delay);
		}
		scheduleTriggered(Simulation.NORMAL, delay);
	}

	/**
	 * Refuses a delay that is not a number: an event due then is in no order with any
	 * other, and a routine waiting on none would go on at once, so a figure computed
	 * wrong would pass for a real one.
	 * @param delay the delay
	 * @throws IllegalArgumentException when it is not a number
	 */
	static void requireNumber(double delay) {
		if (Double.isNaN(delay)) {
			throw new IllegalArgumentException("A delay that is not a number");
		}
	}

}
