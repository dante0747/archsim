package io.archsim.engine.sweep;

import io.archsim.model.codec.JsonEnum;

/** Why a load sweep saturates where it does (ADR-0119). */
public enum SaturationReason implements JsonEnum {

	/**
	 * The design stopped keeping up: successful throughput below 95% of the offered load.
	 */
	THROUGHPUT("throughput"),

	/** The tail latency jumped. */
	LATENCY("latency");

	private final String json;

	SaturationReason(String json) {
		this.json = json;
	}

	@Override
	public String json() {
		return this.json;
	}

}
