/**
 * A model change judged in-sample by ADR-0126's rules: the kept runs two engine labels
 * re-simulated, paired by run, the knee by an exact one-sided sign test beyond the
 * simulator's seed noise, each check of how the model reaches its knee by McNemar's exact
 * one-sided test, and the targets the change named.
 */
@NullMarked
package io.archsim.benchmarks.judgement;

import org.jspecify.annotations.NullMarked;
