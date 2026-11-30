package ru.orbita.copy;

import java.util.*;

/** Attribution decisions for manual trades; the service owns locks and persistence. */
public final class ManualPositionRules {
  private ManualPositionRules() {}

  record Allocation(long manualAfter, long copiedAfter, long manualDelta, long copiedDelta) {
    void apply(MirrorPosition position, MirrorTradeReceipt receipt) {
      position.manualLots = manualAfter;
      position.copiedLots = copiedAfter;
      receipt.manualLotsApplied = manualDelta;
      receipt.copiedLotsApplied = copiedDelta;
    }
  }

  static Allocation allocation(MirrorPosition position, boolean buy, long lots) {
    if (buy)
      return new Allocation(Math.addExact(position.manualLots, lots), position.copiedLots, lots, 0);
    long manual = Math.min(position.manualLots, lots), copied = lots - manual;
    if (copied > position.copiedLots) return null;
    return new Allocation(
        position.manualLots - manual, position.copiedLots - copied, -manual, -copied);
  }

  static Map<String, Long> outstanding(Map<String, String> cycles, List<CopyIntent> intents) {
    var outstanding = new HashMap<String, Long>();
    for (var intent : intents) {
      String cycle = cycles.get(intent.executionId);
      if (cycle == null) return null;
      outstanding.merge(
          cycle, intent.executedLots * ("BUY".equals(intent.side) ? 1 : -1), Long::sum);
    }
    return outstanding;
  }

  static String singleOutstandingCycle(
      Map<String, Long> outstanding, List<MirrorTradeReceipt> receipts) {
    for (var receipt : receipts) {
      if (receipt.sourceCycleId == null) return null;
      outstanding.merge(receipt.sourceCycleId, receipt.copiedLotsApplied, Long::sum);
    }
    var positive =
        outstanding.entrySet().stream()
            .filter(e -> e.getValue() > 0)
            .map(Map.Entry::getKey)
            .toList();
    return positive.size() == 1 ? positive.getFirst() : null;
  }
}
