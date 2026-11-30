package ru.orbita.copy;

import java.math.BigDecimal;
import java.util.*;
import ru.orbita.broker.BrokerGateway.*;

/** Expected holdings and qualified broker pieces, with no access to repositories or gateways. */
public final class PositionReconciliationRules {
  private PositionReconciliationRules() {}

  static Map<String, BigDecimal> sourceLots(List<SourceExecutionState> events) {
    Map<String, BigDecimal> result = new HashMap<>();
    for (var e : events)
      result.merge(
          e.instrumentId,
          e.lots.multiply(BigDecimal.valueOf("BUY".equals(e.side) ? 1 : -1)),
          BigDecimal::add);
    return result;
  }

  static Map<String, Long> mirrorLots(List<MirrorPosition> positions) {
    Map<String, Long> result = new HashMap<>();
    for (var p : positions) result.put(p.instrumentId, p.copiedLots + p.manualLots);
    return result;
  }

  static BigDecimal pieces(PositionEvidence evidence, String id) {
    return evidence.positions().stream()
        .filter(p -> p.instrumentId().equals(id))
        .map(Position::totalPieces)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  static boolean inventoryQualified(PositionEvidence source, PositionEvidence mirror, String id) {
    return source.positions().stream()
            .filter(p -> p.instrumentId().equals(id))
            .allMatch(Position::availabilityQualified)
        && mirror.positions().stream()
            .filter(p -> p.instrumentId().equals(id))
            .allMatch(Position::availabilityQualified);
  }
}
