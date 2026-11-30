package ru.orbita.copy;

import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.broker.BrokerGateway;
import ru.orbita.control.*;
import ru.orbita.journal.JournalEntry;

/**
 * Independent manual trades are attributed only while the instrument remains paused. No trading
 * command.
 */
@Service
public class ManualReconciliationService {
  private final ManualReconciliationRepository repository;
  private final TransactionTemplate tx;
  private final ControlService control;
  private final ObjectProvider<BrokerGateway> gateways;
  private final OrbitaProperties properties;
  private final Clock clock;

  public ManualReconciliationService(
      ManualReconciliationRepository repository,
      TransactionTemplate tx,
      ControlService control,
      ObjectProvider<BrokerGateway> gateways,
      OrbitaProperties properties,
      Clock clock) {
    this.repository = repository;
    this.tx = tx;
    this.control = control;
    this.gateways = gateways;
    this.properties = properties;
    this.clock = clock;
  }

  public void reconcilePaused() {
    var paused =
        control.instruments().stream()
            .filter(ControlService.InstrumentStatus::paused)
            .map(ControlService.InstrumentStatus::instrumentId)
            .collect(java.util.stream.Collectors.toSet());
    if (paused.isEmpty()) return;
    var boundary = control.status().observationBoundary();
    var gateway = gateways.getIfAvailable();
    if (boundary == null || gateway == null) return;
    BrokerGateway.History history;
    try {
      history = gateway.mirrorHistory(boundary, clock.instant());
    } catch (RuntimeException e) {
      PersistenceBoundary.rethrowBrokerPersistence(e);
      return;
    }
    if (!history.complete()) return;
    for (var trade : history.executions()) {
      if (!properties.mirrorAccount().equals(trade.accountId())
          || !paused.contains(trade.instrumentId())
          || trade.executedAt() == null) continue;
      tx.executeWithoutResult(
          _ -> {
            control.gate();
            String id = CopyService.key(trade.accountId(), trade.tradeId());
            if (repository.receipt(id) != null) return;
            boolean program = repository.recordedFills(trade.tradeId()) > 0;
            if (program) return;
            boolean unresolved = repository.unresolvedIntents(trade.instrumentId()) > 0;
            if (unresolved) return;
            long lots;
            try {
              lots = trade.lots().longValueExact();
            } catch (ArithmeticException e) {
              return;
            }
            if (lots <= 0) return;
            MirrorPosition position = repository.lockPosition(trade.instrumentId());
            if (position == null) {
              position = new MirrorPosition(trade.instrumentId());
              repository.addPosition(position);
            }
            var receipt = new MirrorTradeReceipt();
            receipt.id = id;
            receipt.instrumentId = trade.instrumentId();
            receipt.side = trade.side().name();
            receipt.lots = lots;
            receipt.executedAt = trade.executedAt();
            var allocation =
                ManualPositionRules.allocation(
                    position, trade.side() == BrokerGateway.Side.BUY, lots);
            if (allocation == null) return;
            if (allocation.copiedDelta() < 0)
              receipt.sourceCycleId = singleOutstandingCycle(trade.instrumentId());
            allocation.apply(position, receipt);
            repository.addReceipt(receipt);
            repository.appendJournal(
                new JournalEntry(
                    clock.instant(),
                    "MANUAL_TRADE_RECONCILED",
                    trade.instrumentId(),
                    "brokerTrade="
                        + trade.tradeId()
                        + " "
                        + trade.side()
                        + " lots="
                        + lots
                        + " manualDelta="
                        + receipt.manualLotsApplied
                        + " copiedDelta="
                        + receipt.copiedLotsApplied
                        + "; проданные лоты не восстанавливаются"));
          });
    }
  }

  private String singleOutstandingCycle(String instrument) {
    Map<String, String> cycles;
    try {
      cycles = SourceCycles.map(repository.orderedExecutions(instrument));
    } catch (SourceCycles.UnprovenHistory unproven) {
      return null;
    }
    var outstanding =
        ManualPositionRules.outstanding(cycles, repository.executedIntents(instrument));
    if (outstanding == null) return null;
    return ManualPositionRules.singleOutstandingCycle(
        outstanding, repository.copiedHoldingReceipts(instrument));
  }
}
