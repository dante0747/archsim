package io.archsim.engine.reporting;

import java.util.OptionalLong;

import tools.jackson.databind.node.ObjectNode;

import io.archsim.engine.runtime.NodeMetrics;

/**
 * A part's accounting over the whole run, as a report writes it: how its requests ended,
 * and whether that adds up. It holds when every request that arrived ended once or is
 * still in progress, none was answered more often than it had arrived, and, for a part
 * that links call, once the run drained, its arrivals are the attempts its links counted
 * making to it: a count kept apart from the part's own, so a call lost or counted twice
 * between them shows.
 */
final class PartAccounting {

	private PartAccounting() {
	}

	/**
	 * A part's accounting.
	 * @param metrics the part's own counts
	 * @param linkAttempts the attempts the links into the part made, over the whole run;
	 * empty when no link calls it, as for a client group, or when the run ended with
	 * calls still on their way, which the part has not counted yet
	 * @return its arrivals, how they ended, the requests in progress and whether it holds
	 */
	static ObjectNode write(NodeMetrics metrics, OptionalLong linkAttempts) {
		ObjectNode accounting = Figures.NODES.objectNode();
		long arrivals = metrics.arrivals().total();
		long completed = metrics.completed().total();
		long failed = metrics.failedDownstream().total();
		long rejected = metrics.rejectedTotal();
		long inProgress = metrics.inflight().value();
		accounting.put("arrivals", arrivals);
		accounting.put("completed", completed);
		accounting.put("failedDownstream", failed);
		accounting.put("rejected", rejected);
		accounting.put("inProgress", inProgress);
		boolean addsUp = arrivals == completed + failed + rejected + inProgress;
		boolean noneAnsweredTwice = metrics.inflight().runLow() >= 0;
		boolean matchesItsLinks = linkAttempts.isEmpty() || linkAttempts.getAsLong() == arrivals;
		accounting.put("invariantHolds", addsUp && noneAnsweredTwice && matchesItsLinks);
		return accounting;
	}

}
