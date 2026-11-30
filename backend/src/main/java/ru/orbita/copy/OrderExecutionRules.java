package ru.orbita.copy;

import java.util.Set;
import ru.orbita.broker.BrokerGateway.*;

/** Execution validation and intent state transitions; no persistence or notification effects. */
public final class OrderExecutionRules {
  private OrderExecutionRules() {}

  static boolean validFill(Fill fill, BrokerFill previous, Set<String> incomingTradeIds) {
    return !(fill.tradeId() == null
        || fill.tradeId().isBlank()
        || !incomingTradeIds.add(fill.tradeId())
        || fill.lots() == null
        || fill.lots().signum() <= 0
        || fill.price() == null
        || fill.price().signum() <= 0
        || fill.currency() == null
        || fill.currency().isBlank()
        || fill.executedAt() == null
        || previous != null
            && (previous.lots.compareTo(fill.lots()) != 0
                || previous.price.compareTo(fill.price()) != 0
                || !previous.currency.equalsIgnoreCase(fill.currency())));
  }

  static void markUnknown(CopyIntent i) {
    i.acceptanceOrderReconciled = false;
    i.acceptanceReconciled = false;
    i.status = "UNKNOWN";
    i.reason =
        TradeNotificationText.preserveSkipReasons(
            i.reason, "Неопределённый результат заявки; резерв сохранён");
  }

  static void finish(CopyIntent i) {
    i.skippedLots = i.lots - i.executedLots;
    i.status = "FINAL";
    i.reservedLots = 0;
    // Fee reserve is released only after independent final commission reconciliation.
    i.reservedMoney = i.commissionReserve;
  }

  static void markActive(CopyIntent i, OrderStatus status) {
    i.acceptanceOrderReconciled = false;
    i.acceptanceReconciled = false;
    i.status = i.cancellationPending ? "CANCEL_STARTED" : "ACTIVE";
    if (status == OrderStatus.PARTIALLY_FILLED) i.reserveRemainingBuyPrincipal();
  }

  static void halt(CopyIntent i) {
    i.status = "HALTED";
    i.reservedLots = 0;
    i.reservedMoney = i.commissionReserve;
    i.reason =
        TradeNotificationText.preserveSkipReasons(
            i.reason,
            "Подтверждённый отказ из-за остановки торгов; ожидание прежней лучшей встречной цены");
  }

  static void reopenAcceptanceEvidence(CopyIntent i) {
    i.skippedLots = i.lots - i.executedLots;
    i.acceptanceOrderReconciled = false;
    i.acceptanceReconciled = false;
    // The former final fee cannot qualify an acceptance attempt whose execution changed.
    // The existing independent-fee pass will read it again before R125 can be cleared.
    if (i.acceptanceAttempt) i.actualCommission = null;
  }
}
