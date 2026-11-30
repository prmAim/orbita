package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import ru.orbita.broker.BrokerGateway.*;

class OrderExecutionRulesTest {
  private CopyIntent intent() {
    var i = new CopyIntent();
    i.lots = 10;
    i.executedLots = 3;
    i.reservedMoney = new BigDecimal("100");
    i.commissionReserve = new BigDecimal("4");
    i.reservedLots = 7;
    i.acceptanceOrderReconciled = true;
    i.acceptanceReconciled = true;
    return i;
  }

  @Test
  void unknownOutcomeRetainsAllReservationsAndInvalidatesAcceptance() {
    var i = intent();
    OrderExecutionRules.markUnknown(i);
    assertThat(i.status).isEqualTo("UNKNOWN");
    assertThat(i.reservedMoney).isEqualByComparingTo("100");
    assertThat(i.reservedLots).isEqualTo(7);
    assertThat(i.acceptanceOrderReconciled).isFalse();
    assertThat(i.acceptanceReconciled).isFalse();
  }

  @Test
  void finalExecutionRetainsFeeReserveUntilIndependentReconciliation() {
    var i = intent();
    OrderExecutionRules.finish(i);
    assertThat(i.status).isEqualTo("FINAL");
    assertThat(i.skippedLots).isEqualTo(7);
    assertThat(i.reservedLots).isZero();
    assertThat(i.reservedMoney).isEqualByComparingTo("4");
  }

  @Test
  void lateFillInvalidatesPreviouslyQualifiedFeeOnlyForAcceptanceAttempt() {
    var i = intent();
    i.acceptanceAttempt = true;
    i.actualCommission = BigDecimal.ONE;
    OrderExecutionRules.reopenAcceptanceEvidence(i);
    assertThat(i.actualCommission).isNull();
    assertThat(i.acceptanceReconciled).isFalse();
    i.acceptanceAttempt = false;
    i.actualCommission = BigDecimal.ONE;
    OrderExecutionRules.reopenAcceptanceEvidence(i);
    assertThat(i.actualCommission).isEqualTo(BigDecimal.ONE);
  }

  @Test
  void activeEvidenceDoesNotCancelPendingCancellation() {
    var i = intent();
    i.cancellationPending = true;
    OrderExecutionRules.markActive(i, OrderStatus.NEW);
    assertThat(i.status).isEqualTo("CANCEL_STARTED");
    assertThat(i.acceptanceReconciled).isFalse();
    OrderExecutionRules.halt(i);
    assertThat(i.status).isEqualTo("HALTED");
    assertThat(i.reservedMoney).isEqualByComparingTo("4");
    assertThat(i.reservedLots).isZero();
  }

  @Test
  void duplicateAndConflictingFillsAreRejectedButDecimalScaleIsIgnored() {
    var fill =
        new Fill(
            "trade", BigDecimal.ONE, BigDecimal.TEN, "RUB", Instant.parse("2026-11-29T00:00:00Z"));
    var ids = new HashSet<String>();
    assertThat(OrderExecutionRules.validFill(fill, null, ids)).isTrue();
    assertThat(OrderExecutionRules.validFill(fill, null, ids)).isFalse();
    var previous = new BrokerFill();
    previous.lots = new BigDecimal("1.00");
    previous.price = new BigDecimal("10.0");
    previous.currency = "rub";
    assertThat(OrderExecutionRules.validFill(fill, previous, new HashSet<>())).isTrue();
    previous.price = BigDecimal.ONE;
    assertThat(OrderExecutionRules.validFill(fill, previous, new HashSet<>())).isFalse();
  }
}
