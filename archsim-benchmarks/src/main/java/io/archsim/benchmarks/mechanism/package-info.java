/**
 * How a run's model reaches its knee, beside where it is (ADR-0126): each modelled
 * container's busy cores at every step up to both knees, the latency curve's shape at
 * equal shares of each side's own knee, and what bounds each side's knee. A knee in the
 * right place with the wrong mechanism is not an accurate prediction.
 */
@NullMarked
package io.archsim.benchmarks.mechanism;

import org.jspecify.annotations.NullMarked;
