package io.archsim.parity;

import java.util.Map;

/**
 * Where the Java's catalog departs from the frozen engine's because engine 1.6.6 counts a
 * delivery whose visibility timeout runs out among a message's deliveries (ADR-0135),
 * where the frozen engine counted only the deliveries that failed: the descriptions of a
 * message queue's {@code maxDeliveries} and {@code visibilityTimeoutS} say so. Read as
 * the frozen engine's all the same, those descriptions alone, word for word; any other
 * change to them is compared as written.
 */
final class RedeliveryDepartures {

	/** The description of a queue's deliveries, as the Java writes it. */
	private static final String DESCRIBED_DELIVERIES = "Delivery attempts per message, including one whose visibility "
			+ "timeout runs out; after the last fails or runs out, the message goes to the dead-letter queue.";

	/** The description of a queue's deliveries, as the frozen engine wrote it. */
	private static final String RECORDED_DELIVERIES = "Delivery attempts per message; after the last failure it goes "
			+ "to the dead-letter queue.";

	/** The description of a queue's visibility timeout, as the Java writes it. */
	private static final String DESCRIBED_TIMEOUT = "A message being processed longer than this is delivered again to "
			+ "another consumer, and the delivery that ran out counts toward max deliveries (SQS visibility timeout, "
			+ "Pub/Sub ack deadline). Empty = technology default (SQS 30 s, Pub/Sub 10 s, none for brokers with "
			+ "consumer acks).";

	/** The description of a queue's visibility timeout, as the frozen engine wrote it. */
	private static final String RECORDED_TIMEOUT = "A message being processed longer than this is delivered again to "
			+ "another consumer (SQS visibility timeout, Pub/Sub ack deadline). Empty = technology default "
			+ "(SQS 30 s, Pub/Sub 10 s, none for brokers with consumer acks).";

	/**
	 * Each description as the Java writes it, to the frozen engine's. The Java's are
	 * copies of the model's, which its package keeps to itself, rather than references,
	 * so that a later rewording fails the parity checks instead of passing as this
	 * departure.
	 */
	private static final Map<String, String> RECORDED = Map.ofEntries(
			Map.entry(DESCRIBED_DELIVERIES, RECORDED_DELIVERIES), Map.entry(DESCRIBED_TIMEOUT, RECORDED_TIMEOUT));

	private RedeliveryDepartures() {
	}

	/**
	 * A text of the Java's output as the frozen engine wrote it: a message queue's
	 * description of its deliveries or its visibility timeout as it was.
	 * @param java the Java's text
	 * @return the text, its description put back
	 */
	static String asRecordedText(String java) {
		return RECORDED.getOrDefault(java, java);
	}

}
