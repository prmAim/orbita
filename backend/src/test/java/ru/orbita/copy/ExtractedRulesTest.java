package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import ru.orbita.broker.BrokerGateway.*;

class ExtractedRulesTest {
  private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
  private static final Instrument INSTRUMENT =
      new Instrument("x", 10, new BigDecimal("0.01"), "RUB", true, true, true);

  private ResourceEvidence quote(
      BigDecimal money, BigDecimal fee, Map<UUID, BigDecimal> reflected) {
    return new ResourceEvidence(
        "mirror",
        INSTRUMENT,
        money,
        20,
        30,
        fee,
        BigDecimal.ONE,
        NOW,
        NOW,
        true,
        "test",
        null,
        reflected);
  }

  private SourceExecution execution(String order, String lots, String currency, Instant at) {
    return new SourceExecution(
        "source",
        "trade",
        order,
        "x",
        Side.BUY,
        new BigDecimal(lots),
        BigDecimal.TEN,
        currency,
        at,
        NOW);
  }

  private SourceExecutionState state(String id, String side, String lots) {
    var e = new SourceExecutionState();
    e.id = id;
    e.accountId = "source";
    e.tradeId = "trade";
    e.sourceOrderId = id;
    e.instrumentId = "x";
    e.side = side;
    e.lots = new BigDecimal(lots);
    e.price = BigDecimal.TEN;
    e.currency = "RUB";
    e.executedAt = NOW;
    e.receivedAt = NOW;
    e.coefficient = BigDecimal.ONE;
    e.ratioNumerator = BigInteger.ONE;
    e.ratioDenominator = BigInteger.ONE;
    return e;
  }

  @Test
  void sourceIdentityPreservesNumericAndCurrencyNormalization() {
    var e = state("order", "BUY", "1");
    assertThat(SourceExecutionRules.same(e, execution("order", "1.00", "rub", NOW.plusNanos(499))))
        .isTrue();
    assertThat(SourceExecutionRules.same(e, execution("order", "1", "RUB", NOW.plusNanos(500))))
        .isFalse();
    assertThat(SourceExecutionRules.sameExceptTime(e, execution("other", "1", "RUB", NOW)))
        .isFalse();
  }

  @Test
  void aliasAllowsUnknownOrderButNotConflictingKnownOrder() {
    assertThat(
            SourceExecutionRules.aliasPairMatches(
                execution("", "1", "rub", NOW), execution("order", "1.0", "RUB", NOW)))
        .isTrue();
    assertThat(
            SourceExecutionRules.aliasPairMatches(
                execution("other", "1", "RUB", NOW), execution("order", "1", "RUB", NOW)))
        .isFalse();
    assertThat(SourceExecutionRules.aliasPairMatches(null, execution("order", "1", "RUB", NOW)))
        .isFalse();
  }

  @Test
  void fingerprintNormalizesAmountsAndCurrencyButRetainsExactTime() {
    var first = SourceExecutionRules.aliasFingerprint(execution("order", "1.00", "rub", NOW));
    assertThat(first)
        .isEqualTo(SourceExecutionRules.aliasFingerprint(execution("other", "1", "RUB", NOW)));
    assertThat(first)
        .isNotEqualTo(
            SourceExecutionRules.aliasFingerprint(
                execution("order", "1", "RUB", NOW.plusNanos(1))));
  }

  @Test
  void sourceValidationRejectsWrongAccountAndNonpositiveQuantity() {
    assertThatCode(
            () -> SourceExecutionRules.validate(execution("order", "1", "RUB", null), "source"))
        .doesNotThrowAnyException();
    assertThatThrownBy(
            () -> SourceExecutionRules.validate(execution("order", "1", "RUB", NOW), "other"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> SourceExecutionRules.validate(execution("order", "0", "RUB", NOW), "source"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void buyBudgetIncludesBothFeesAndUnreflectedReservations() {
    var q = quote(new BigDecimal("105"), new BigDecimal("3"), Map.of());
    assertThat(BuyResourceRules.buyAffordable(1, INSTRUMENT, BigDecimal.TEN, q, BigDecimal.ONE))
        .isTrue();
    assertThat(
            BuyResourceRules.buyAffordable(
                1, INSTRUMENT, BigDecimal.TEN, q, new BigDecimal("1.01")))
        .isFalse();
    assertThat(
            BuyResourceRules.buyAffordable(
                0, INSTRUMENT, BigDecimal.TEN, q, new BigDecimal("1000")))
        .isTrue();
    assertThat(BuyResourceRules.buyTotalCost(1, INSTRUMENT, BigDecimal.TEN, q))
        .isEqualByComparingTo("104");
  }

  @Test
  void reservationCoverageRejectsOverstatement() {
    var i = new CopyIntent();
    i.id = UUID.randomUUID();
    i.reservedMoney = BigDecimal.TEN;
    assertThat(
            BuyResourceRules.unreflectedReservations(
                List.of(i),
                quote(BigDecimal.TEN, BigDecimal.ONE, Map.of(i.id, new BigDecimal("4")))))
        .isEqualByComparingTo("6");
    assertThatThrownBy(
            () ->
                BuyResourceRules.unreflectedReservations(
                    List.of(i),
                    quote(BigDecimal.TEN, BigDecimal.ONE, Map.of(i.id, new BigDecimal("11")))))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void quoteFreshnessHasInclusiveFiveSecondBoundary() {
    var q = quote(BigDecimal.TEN, BigDecimal.ONE, Map.of());
    assertThat(BuyResourceRules.qualified(q, INSTRUMENT, "rub", "mirror")).isTrue();
    assertThat(BuyResourceRules.qualified(q, INSTRUMENT, "RUB", "other")).isFalse();
    assertThat(BuyResourceRules.fresh(q, NOW.plusSeconds(5))).isTrue();
    assertThat(BuyResourceRules.fresh(q, NOW.plusSeconds(5).plusNanos(1))).isFalse();
    assertThat(BuyResourceRules.fresh(q, NOW.minusNanos(1))).isFalse();
  }

  @Test
  void nondecreasingCostRejectsContradictionsWithoutRecordingThem() {
    var observed = new HashMap<Long, BigDecimal>();
    observed.put(2L, new BigDecimal("20"));
    assertThat(BuyResourceRules.recordNondecreasingBuyCost(observed, 1, new BigDecimal("21")))
        .isFalse();
    assertThat(observed).doesNotContainKey(1L);
    assertThat(BuyResourceRules.recordNondecreasingBuyCost(observed, 3, new BigDecimal("20")))
        .isTrue();
    assertThat(
            BuyResourceRules.sameBuySnapshot(
                quote(new BigDecimal("10.0"), BigDecimal.ONE, Map.of()),
                quote(BigDecimal.TEN, new BigDecimal("2"), Map.of())))
        .isTrue();
  }

  @Test
  void manualSaleConsumesManualBeforeCopiedAndRejectsOversale() {
    var p = new MirrorPosition("x");
    p.manualLots = 3;
    p.copiedLots = 5;
    var plan = ManualPositionRules.allocation(p, false, 6);
    assertThat(plan.manualDelta()).isEqualTo(-3);
    assertThat(plan.copiedDelta()).isEqualTo(-3);
    assertThat(p.manualLots).isEqualTo(3);
    var receipt = new MirrorTradeReceipt();
    plan.apply(p, receipt);
    assertThat(p.manualLots).isZero();
    assertThat(p.copiedLots).isEqualTo(2);
    assertThat(receipt.copiedLotsApplied).isEqualTo(-3);
    assertThat(ManualPositionRules.allocation(p, false, 3)).isNull();
    assertThat(p.copiedLots).isEqualTo(2);
  }

  @Test
  void manualBuyOverflowDoesNotChangePosition() {
    var p = new MirrorPosition("x");
    p.manualLots = Long.MAX_VALUE;
    assertThatThrownBy(() -> ManualPositionRules.allocation(p, true, 1))
        .isInstanceOf(ArithmeticException.class);
    assertThat(p.manualLots).isEqualTo(Long.MAX_VALUE);
  }

  @Test
  void ambiguousOrUnattributedCyclesRemainUnproven() {
    var p = new CopyIntent();
    p.executionId = "buy";
    p.executedLots = 3;
    p.side = "BUY";
    assertThat(ManualPositionRules.outstanding(Map.of(), List.of(p))).isNull();
    var sums = ManualPositionRules.outstanding(Map.of("buy", "cycle"), List.of(p));
    assertThat(ManualPositionRules.singleOutstandingCycle(sums, List.of())).isEqualTo("cycle");
    assertThat(
            ManualPositionRules.singleOutstandingCycle(
                new HashMap<>(Map.of("a", 1L, "b", 1L)), List.of()))
        .isNull();
    assertThat(ManualPositionRules.singleOutstandingCycle(sums, List.of(new MirrorTradeReceipt())))
        .isNull();
  }

  @Test
  void recoveryTargetsPreserveSoldShareAndActualHolding() {
    var result =
        RecoveryTargets.calculate(
            List.of(state("buy", "BUY", "10"), state("sell", "SELL", "4")), 8, false);
    assertThat(result.retainedLots()).containsEntry("buy", 6L);
    assertThat(result.result().targetLots()).isEqualTo(6);
    assertThat(result.result().sellLots()).isEqualTo(2);
    assertThat(result.result().buyLots()).isZero();
  }

  @Test
  void reconciliationUsesSignedSourceLotsAndCombinedMirrorHoldings() {
    assertThat(
            PositionReconciliationRules.sourceLots(
                    List.of(state("a", "BUY", "2.5"), state("b", "SELL", "1")))
                .get("x"))
        .isEqualByComparingTo("1.5");
    var p = new MirrorPosition("x");
    p.manualLots = 2;
    p.copiedLots = 3;
    assertThat(PositionReconciliationRules.mirrorLots(List.of(p))).containsEntry("x", 5L);
    var evidence =
        new PositionEvidence(
            "source",
            List.of(new Position("x", BigDecimal.ONE, BigDecimal.TEN)),
            NOW,
            NOW,
            true,
            "");
    assertThat(PositionReconciliationRules.pieces(evidence, "x")).isEqualByComparingTo("11");
    assertThat(PositionReconciliationRules.pieces(evidence, "missing")).isZero();
  }

  @Test
  void shadowIdentityRetainsStricterTimestampComparison() {
    var e = state("order", "BUY", "1");
    assertThat(AcceptanceRules.matches(e, execution("", "1.00", "rub", NOW))).isTrue();
    assertThat(AcceptanceRules.matches(e, execution("order", "1", "RUB", NOW.plusNanos(1))))
        .isFalse();
  }
}
