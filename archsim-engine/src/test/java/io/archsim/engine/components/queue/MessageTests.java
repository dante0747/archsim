package io.archsim.engine.components.queue;

import org.junit.jupiter.api.Test;

import io.archsim.engine.runtime.MessageLosses;
import io.archsim.engine.runtime.Request;
import io.archsim.model.document.RequestType;

import static org.assertj.core.api.Assertions.assertThat;

/** A message's deliveries and the lease of the consumer that holds it. */
class MessageTests {

	private final Message message = new Message(
			Request.withoutTrace(new Request.Arrival(7, RequestType.READ, 3, 0, true), new MessageLosses()), 10, 5);

	@Test
	void leasedUnder_aLaterLease_isFalse() {
		Message.Lease first = this.message.lease();

		this.message.lease();

		assertThat(this.message.leasedUnder(first)).isFalse();
	}

	@Test
	void returnLease_theCurrentLease_releasesIt() {
		Message.Lease lease = this.message.lease();

		this.message.returnLease(lease);

		assertThat(this.message.leasedUnder(lease)).isFalse();
	}

	@Test
	void reappear_aMessageWhoseSecondDeliveryRanOut_countsBothDeliveriesWithoutALease() {
		this.message.lease();
		this.message.delivered();
		Message.Lease lease = this.message.lease();

		Message copy = this.message.reappear();

		assertThat(copy.deliveries()).isEqualTo(2);
		assertThat(copy.leasedUnder(lease)).isFalse();
	}

	@Test
	void reappeared_aMessageThatReappeared_isLeftToItsCopy() {
		this.message.lease();

		Message copy = this.message.reappear();

		assertThat(this.message.reappeared()).isTrue();
		assertThat(copy.reappeared()).isFalse();
	}

	@Test
	void delivery_aMessage_isTheRequestSentWhenPublished() {
		Request delivery = this.message.delivery();

		assertThat(delivery.arrival().sentAt()).isEqualTo(10.0);
		assertThat(delivery.arrival().id()).isEqualTo(7);
	}

}
