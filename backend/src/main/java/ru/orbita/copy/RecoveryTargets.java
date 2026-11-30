package ru.orbita.copy;

import java.util.*;

/** Computes retained historical targets without loading data or creating intents. */
public final class RecoveryTargets {
  private RecoveryTargets() {}

  record Plan(Map<String, Long> retainedLots, PositionRecovery.Result result) {}

  static Plan calculate(List<SourceExecutionState> events, long actual, boolean closed) {
    var retained =
        PositionRecovery.retainedSequentially(
            events.stream()
                .map(
                    e ->
                        new PositionRecovery.Step(
                            e.id,
                            e.sourceOrderId,
                            "BUY".equals(e.side),
                            e.lots,
                            "BUY".equals(e.side) && e.coefficient != null
                                ? new Rational(e.ratioNumerator, e.ratioDenominator)
                                : Rational.ZERO))
                .toList());
    var retainedLots = PositionRecovery.allocateRetainedLots(retained);
    long target = retainedLots.values().stream().mapToLong(Long::longValue).sum();
    var result =
        new PositionRecovery.Result(
            target,
            Math.max(0, target - actual),
            Math.max(0, actual - target),
            retained.stream().map(r -> r.contribution().decimal(100)).toList(),
            closed ? "CLOSED" : "PROPORTIONAL_REMAINDER");
    return new Plan(Map.copyOf(retainedLots), result);
  }
}
