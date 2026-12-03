/**
 * Whether a kept run's model agrees with its own calibration ({@code calibration-check},
 * ADR-0125): the model of its predictions simulated again at each rate of its calibration
 * staircase, against what the passes measured there, before any load step is looked at.
 */
@NullMarked
package io.archsim.benchmarks.consistency;

import org.jspecify.annotations.NullMarked;
