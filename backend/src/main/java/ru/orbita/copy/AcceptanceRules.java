package ru.orbita.copy;

import java.math.BigDecimal;
import ru.orbita.broker.BrokerGateway.*;

/** Domain rules evaluated from supplied values, without I/O or transactions. */
public final class AcceptanceRules {
  private AcceptanceRules() {}

  static boolean matches(SourceExecutionState e, SourceExecution actual) {
    return (actual.sourceOrderId() == null
            || actual.sourceOrderId().isBlank()
            || e.sourceOrderId.equals(actual.sourceOrderId()))
        && e.instrumentId.equals(actual.instrumentId())
        && e.side.equals(actual.side().name())
        && e.lots.compareTo(actual.lots()) == 0
        && e.price.compareTo(actual.price()) == 0
        && e.currency.equalsIgnoreCase(actual.currency())
        && e.executedAt.equals(actual.executedAt());
  }

  static boolean liveMatches(CopyIntent intent, OrderEvidence independent, String mirrorAccount) {
    return independent.known()
        && mirrorAccount.equals(independent.accountId())
        && intent.instrumentId.equals(independent.instrumentId())
        && intent.executedLots == independent.lotsExecuted()
        && independent.side() == Side.valueOf(intent.side)
        && independent.fills().stream()
                .map(Fill::lots)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .compareTo(BigDecimal.valueOf(intent.executedLots))
            == 0;
  }

  static BigDecimal executedPrincipal(OrderEvidence independent, Instrument instrument) {
    return independent.fills().stream()
        .map(f -> f.lots().multiply(BigDecimal.valueOf(instrument.lotSize())).multiply(f.price()))
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }
}
