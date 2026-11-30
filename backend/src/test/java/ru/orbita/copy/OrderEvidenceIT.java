package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.orbita.broker.BrokerGateway.*;
import ru.orbita.broker.OrderSdkEvidence;
import ru.orbita.control.*;

@SpringBootTest(
    properties = {
      "orbita.source-account=source", "orbita.mirror-account=mirror",
      "orbita.margin-disabled-confirmed=true", "orbita.worker.enabled=false"
    })
@Import(CopyLifecycleIT.Fixture.class)
class OrderEvidenceIT {
  @Autowired OrderEvidenceJournal evidenceJournal;
  @Autowired CopyService copies;
  @Autowired TradingService trading;
  @Autowired ControlService control;
  @Autowired AlgorithmVersion algorithms;
  @Autowired CopyLifecycleIT.MutableClock clock;
  @Autowired CopyLifecycleIT.Simulator broker;
  @Autowired JdbcTemplate db;
  @Autowired DurableSourceFeedJournal feed;
  @Autowired ru.orbita.runtime.ApplicationReadiness readiness;
  @Autowired ReconciliationService reconciliation;
  @Autowired PositionRecoveryService recovery;
  @Autowired org.springframework.transaction.support.TransactionTemplate tx;

  @Test
  void receiptSurvivesOuterRollbackWhileApplicationReasonAndLinkRollBack() {
    var request = send(3);
    var terminal = state(request, OrderStatus.CANCELLED, 0, 0, 3, null);
    long before = evidenceJournal.highWater();
    long linksBefore = count("ORDER_TRADE_LINK");
    long sequence =
        tx.execute(
            status -> {
              long receipt = evidenceJournal.receive(terminal, false);
              evidenceJournal.rememberLink(receipt, terminal);
              evidenceJournal.invalidateReason(
                  request,
                  terminal.status(),
                  "synthetic rollback",
                  evidenceJournal.history(request));
              evidenceJournal.markApplied(receipt, request.instrumentId());
              assertThat(evidenceJournal.applied(receipt)).isTrue();
              assertThat(evidenceJournal.latestReason(request.requestId())).isPresent();
              status.setRollbackOnly();
              return receipt;
            });
    assertThat(sequence).isGreaterThan(before);
    assertThat(evidenceJournal.pending(before, sequence))
        .singleElement()
        .satisfies(
            p -> {
              assertThat(p.sequence()).isEqualTo(sequence);
              assertThat(p.evidence().requestId()).isEqualTo(request.requestId());
            });
    boolean applied = tx.execute(_ -> evidenceJournal.applied(sequence));
    assertThat(applied).isFalse();
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(count("ORDER_TRADE_LINK")).isEqualTo(linksBefore);
    trading.replayOrderEvidence();
    trading.replayOrderEvidence();
    assertThat(evidenceJournal.pending(before, sequence)).isEmpty();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("FINAL"));
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isOne();
    assertThat(broker.posts).isOne();
  }

  @Test
  void sourceArrivalRollsBackWithCallerAndKeepsFirstQualifiedWindowOnRedelivery() {
    var at = clock.instant();
    var first =
        new ru.orbita.broker.SourceFeedJournal.TimeWindow(at.minusSeconds(1), at.plusSeconds(1));
    var later =
        new ru.orbita.broker.SourceFeedJournal.TimeWindow(at.plusSeconds(9), at.plusSeconds(11));
    tx.executeWithoutResult(
        status -> {
          assertThat(feed.firstReceived("source", "arrival-rollback", at, first)).isEqualTo(at);
          assertThat(feed.receiptTimeWindow("source", "arrival-rollback")).contains(first);
          status.setRollbackOnly();
        });
    assertThat(feed.receiptTimeWindow("source", "arrival-rollback")).isEmpty();
    assertThat(feed.firstReceived("source", "arrival-rollback", at.plusSeconds(10), later))
        .isEqualTo(at.plusSeconds(10));
    assertThat(feed.firstReceived("source", "arrival-rollback", at.plusSeconds(20), first))
        .isEqualTo(at.plusSeconds(10));
    assertThat(feed.receiptTimeWindow("source", "arrival-rollback")).contains(later);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void firstTradeStreamAfterLotSizeChangePreservesFullBuyReserve(boolean legacy) {
    var request = send(3, 10);
    trading.apply(state(request, OrderStatus.NEW, 0, 3, 0, null, "bank-order"), false);
    assertThat(count("ORDER_TRADE_LINK")).isOne();
    if (legacy)
      db.update(
          "update copy_intent set buy_principal_per_lot=null where id=?", request.requestId());
    var reserve = copies.intents().getFirst().reservedMoney();
    broker.instrumentLotSize = 5;
    trading.apply(
        OrderEvidenceFixtures.trade(
            request, "changed-size-fill", 10, "bank-order", clock.instant()),
        false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("UNKNOWN");
              assertThat(i.executedLots()).isZero();
              assertThat(i.reservedMoney()).isEqualByComparingTo(reserve);
            });
    assertThat(copies.positions()).allMatch(p -> p.copiedLots() == 0);
    assertThat(
            db.queryForObject(
                "select count(*) from broker_fill where intent_id=?",
                Long.class,
                request.requestId()))
        .isZero();
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isOne();
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
    assertThat(broker.posts).isOne();
  }

  @Test
  void migratedFinalBuyAcceptsOnlyPreviouslyBookedStreamFills() {
    var request = send(3, 10);
    trading.apply(state(request, OrderStatus.NEW, 0, 3, 0, null, "bank-order"), false);
    var terminal = broker.evidence(request, OrderStatus.CANCELLED, 1);
    trading.apply(terminal, false);
    var booked = terminal.fills().getFirst();
    var duplicate =
        OrderEvidenceFixtures.trade(
            request, booked.tradeId(), 10, "bank-order", booked.executedAt());
    db.update("update copy_intent set buy_principal_per_lot=null where id=?", request.requestId());
    var feeReserve = copies.intents().getFirst().reservedMoney();
    assertThat(feeReserve).isPositive();
    trading.apply(duplicate, false);
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isZero();
    assertThat(copies.intents().getFirst().reservedMoney()).isEqualByComparingTo(feeReserve);
    trading.reconcileCommission(request.requestId(), BigDecimal.ONE, true);
    trading.apply(duplicate, false);
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isZero();
    assertThat(control.instruments()).noneMatch(ControlService.InstrumentStatus::paused);

    trading.apply(
        OrderEvidenceFixtures.trade(
            request, "unbooked-fill", 10, "bank-order", booked.executedAt()),
        false);
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isOne();
    trading.apply(
        OrderEvidenceFixtures.trade(
            request, booked.tradeId(), 10, "bank-order", booked.executedAt().plusSeconds(1)),
        false);
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isEqualTo(2);
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isOne();
              assertThat(i.reservedMoney()).isZero();
            });
    assertThat(copies.positions()).extracting(MirrorPosition.View::copiedLots).containsExactly(1L);
    assertThat(
            db.queryForList(
                "select trade_id from broker_fill where intent_id=?",
                String.class,
                request.requestId()))
        .containsExactly(booked.tradeId());
    assertThat(broker.posts).isOne();
  }

  @Test
  void earlierReceivedFillStateWithoutUuidPreventsZeroQualificationAndReplaysAfterExactLink() {
    var request = send(3, 1);
    var unlinked =
        new OrderRequest("mirror", null, request.instrumentId(), Side.BUY, 3, request.limitPrice());
    trading.apply(
        OrderEvidenceFixtures.stream(
            unlinked,
            OrderStatus.PARTIALLY_FILLED,
            1,
            2,
            0,
            null,
            "bank-order",
            1,
            clock.instant()),
        false);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    trading.apply(
        OrderEvidenceFixtures.terminalStream(
            request, OrderStatus.CANCELLED, "bank-order", 1, clock.instant()),
        false);
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isEqualTo(1);
              assertThat(i.skippedLots()).isEqualTo(2);
            });
    assertThat(count("ORDER_EVIDENCE_RECHECK")).isPositive();
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(broker.posts).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"same-ids", "foreign-account", "other-exchange"})
  void lateStateWithoutUuidRevokesOnlyAfterExactOwnIdLink(String relation) {
    var request = send(3, 1);
    trading.apply(
        OrderEvidenceFixtures.terminalStream(
            request, OrderStatus.CANCELLED, "bank-order", 1, clock.instant()),
        false);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(1);
    var unlinked =
        new OrderRequest(
            relation.equals("foreign-account") ? "foreign" : "mirror",
            null,
            request.instrumentId(),
            Side.BUY,
            3,
            request.limitPrice());
    trading.apply(
        OrderEvidenceFixtures.stream(
            unlinked,
            OrderStatus.PARTIALLY_FILLED,
            1,
            2,
            0,
            null,
            relation.equals("other-exchange") ? "unrelated-order" : "bank-order",
            1,
            clock.instant()),
        false);
    assertThat(count("ORDER_REASON_INVALIDATED")).isEqualTo(relation.equals("same-ids") ? 1 : 0);
    assertThat(copies.intents().getFirst().executedLots())
        .isEqualTo(relation.equals("same-ids") ? 1 : 0);
    assertThat(broker.posts).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = OrderStatus.class,
      names = {"NEW", "REJECTED"})
  void earlierStatusVolumeContradictionPreventsLaterQualifiedReason(OrderStatus badStatus) {
    var request = send(3);
    trading.apply(
        state(
            request,
            badStatus,
            0,
            badStatus == OrderStatus.NEW ? 2 : 3,
            badStatus == OrderStatus.NEW ? 1 : 0,
            null,
            "bank-order"),
        false);
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isPositive();
    trading.apply(qualifiedUnary(request, OrderStatus.REJECTED), false);
    trading.apply(state(request, OrderStatus.REJECTED, 0, 0, 3, 2, "bank-order"), false);
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(broker.posts).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = OrderStatus.class,
      names = {"REJECTED", "CANCELLED"})
  void exactDurableBuyEvidenceRefinesReasonOnceWithoutChangingOutcome(OrderStatus status) {
    var request = send(3);
    trading.apply(qualifiedUnary(request, status), false);
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    trading.apply(state(request, status, 0, 0, 3, 2, "bank-order"), false);
    trading.apply(state(request, status, 0, 0, 3, 2, "bank-order"), false);
    trading.apply(state(request, status, 0, 0, 3, null, "bank-order"), false);
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.reason()).isEqualTo("нехватка средств; подтверждена потоком состояний");
              assertThat(i.executedLots()).isZero();
              assertThat(i.skippedLots()).isEqualTo(3);
              assertThat(i.reservedMoney()).isPositive();
            });
    var refinements =
        copies.journal(0, 200).stream()
            .filter(e -> e.category().equals("ORDER_REASON_QUALIFIED"))
            .toList();
    assertThat(refinements)
        .singleElement()
        .satisfies(
            e -> {
              assertThat(e.detail()).contains("INSUFFICIENT_RESOURCES", status.name(), "f04-b1-v1");
            });
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
    assertThat(control.instruments()).noneMatch(ControlService.InstrumentStatus::paused);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void historicalStreamLotSizeMismatchDeniesOrRevokesResourceReason(boolean alreadyQualified) {
    var request = send(3, 10);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    if (alreadyQualified) {
      trading.apply(state(request, OrderStatus.CANCELLED, 0, 0, 3, 2, "bank-order"), false);
      assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(1);
    }
    var mismatch =
        OrderEvidenceFixtures.terminalStream(
            request, OrderStatus.CANCELLED, "bank-order", 20, clock.instant());
    trading.apply(mismatch, false);
    assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(alreadyQualified ? 1 : 0);
    assertThat(count("ORDER_REASON_INVALIDATED")).isEqualTo(alreadyQualified ? 1 : 0);
    // Later correct evidence and inbox replay still respect the durable contradiction.
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    trading.apply(state(request, OrderStatus.CANCELLED, 0, 0, 3, 2, "bank-order"), false);
    trading.replayOrderEvidence();
    assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(alreadyQualified ? 1 : 0);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isZero();
              assertThat(i.skippedLots()).isEqualTo(3);
            });
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
    assertThat(
            evidenceJournal
                .latestReason(request.requestId())
                .map(OrderEvidenceJournal.ReasonEvidence::reason))
        .isEqualTo(alreadyQualified ? Optional.of(RejectionReason.OTHER) : Optional.empty());
    assertThat(count("ORDER_EVIDENCE_CONTRADICTION")).isPositive();
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"throws", "unqualified", "qualified-throws", "qualified-unqualified"})
  void unavailableReasonMetadataDoesNotPreventKnownUnaryOutcome(String failure) {
    var request = send(3, 10);
    trading.apply(state(request, OrderStatus.CANCELLED, 0, 0, 3, 2, "bank-order"), false);
    boolean qualified = failure.startsWith("qualified-");
    if (qualified) trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    broker.instrumentHook =
        () -> {
          if (failure.endsWith("throws"))
            throw new IllegalStateException("synthetic instrument unavailable");
          broker.instrumentLotSize = 0;
        };
    try {
      trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    } finally {
      broker.instrumentHook = null;
      broker.instrumentLotSize = 10;
    }
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isZero();
              assertThat(i.skippedLots()).isEqualTo(3);
            });
    assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(qualified ? 1 : 0);
    assertThat(count("ORDER_REASON_INVALIDATED")).isEqualTo(qualified ? 1 : 0);
    assertThat(
            evidenceJournal
                .latestReason(request.requestId())
                .map(OrderEvidenceJournal.ReasonEvidence::reason))
        .isEqualTo(qualified ? Optional.of(RejectionReason.OTHER) : Optional.empty());
    if (qualified)
      assertThat(copies.intents().getFirst().reason())
          .contains("OTHER", "независимый размер лота недоступен", "требуется сверка")
          .doesNotContain("опровергнута");
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void filledUnaryDoesNotReadMetadataOnlyNeededForResourceReason() {
    var request = send(3, 10);
    var filled = broker.evidence(request, OrderStatus.FILLED, 3);
    broker.instrumentHook =
        () -> {
          throw new IllegalStateException("filled unary must not need a reason metadata read");
        };
    try {
      trading.apply(filled, false);
    } finally {
      broker.instrumentHook = null;
    }
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isEqualTo(3);
              assertThat(i.skippedLots()).isZero();
            });
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(broker.posts).isEqualTo(1);
  }

  private OrderEvidence qualifiedUnary(OrderRequest request, OrderStatus status) {
    return OrderEvidenceFixtures.unary(request, status, "bank-order", clock.instant());
  }

  @Test
  void lateTradeInvalidatesQualifiedZeroAndKeepsItsExecutionForReconciliation() {
    var request = send(3, 1);
    trading.apply(
        OrderEvidenceFixtures.terminalStream(
            request, OrderStatus.CANCELLED, "bank-order", 1, clock.instant()),
        false);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    assertThat(count("ORDER_REASON_QUALIFIED")).isEqualTo(1);
    trading.apply(trade(request, "late-resource-fill", 1, "bank-order"), false);
    assertThat(count("ORDER_REASON_INVALIDATED")).isEqualTo(1);
    assertThat(
            evidenceJournal
                .latestReason(request.requestId())
                .map(OrderEvidenceJournal.ReasonEvidence::reason))
        .isEqualTo(Optional.of(RejectionReason.OTHER));
    assertThat(count("ORDER_EVIDENCE_RECHECK")).isPositive();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isEqualTo(1);
              assertThat(i.skippedLots()).isEqualTo(2);
            });
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void receivedUnappliedTradePreventsZeroQualificationBeforeItsLinkArrives() {
    var request = send(3, 1);
    trading.apply(trade(request, "unlinked-resource-fill", 1, "bank-order"), false);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    trading.apply(
        OrderEvidenceFixtures.terminalStream(
            request, OrderStatus.CANCELLED, "bank-order", 1, clock.instant()),
        false);
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.executedLots()).isEqualTo(1));
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void savedCancelMutationPreventsAttachingResourceCauseToOriginalPost() {
    var request = send(3);
    control.stop();
    trading.tick();
    assertThat(broker.cancels).isEqualTo(1);
    assertThat(count("CANCEL_STARTED")).isEqualTo(1);
    trading.apply(qualifiedUnary(request, OrderStatus.CANCELLED), false);
    trading.apply(state(request, OrderStatus.CANCELLED, 0, 0, 3, 2, "bank-order"), false);
    assertThat(evidenceJournal.latestReason(request.requestId())).isEmpty();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isZero();
            });
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void latePartialFillInvalidatesAcceptedAttemptUntilNewIndependentReconciliation() {
    var request = send(3, 1);
    trading.apply(
        OrderEvidenceFixtures.stream(
            request,
            OrderStatus.PARTIALLY_FILLED,
            1,
            0,
            2,
            null,
            "exchange-id",
            1,
            clock.instant()),
        false);
    var firstTerminal = broker.evidence(request, OrderStatus.CANCELLED, 1);
    broker.orders.put(request.requestId(), firstTerminal);
    trading.apply(firstTerminal, false);
    trading.reconcileCommission(request.requestId(), BigDecimal.ONE, true);
    broker.bankLots = 1;
    source("evidence-trade", "evidence-order", Side.BUY, 3);
    assertThat(reconciliation.reconcile()).isTrue();
    control.issuePermit(new BigDecimal("1000"));
    control.revokePermit();
    trading.apply(trade(request, "fill-" + request.requestId() + "-1", 1), false);
    assertThatThrownBy(() -> control.issuePermit(new BigDecimal("1000")))
        .isInstanceOf(IllegalStateException.class);
    int before = broker.orderReads;
    broker.finalCommissionAvailable = false;
    broker.orders.put(request.requestId(), broker.evidence(request, OrderStatus.CANCELLED, 2));
    broker.bankLots = 2;
    trading.reconcileOnly();
    assertThat(broker.orderReads).isGreaterThan(before);
    assertThat(reconciliation.reconcile()).isTrue();
    assertThatThrownBy(() -> control.issuePermit(new BigDecimal("1000")))
        .isInstanceOf(IllegalStateException.class);
    broker.finalCommissionAvailable = true;
    trading.reconcileOnly();
    assertThat(reconciliation.reconcile()).isTrue();
    assertThatCode(() -> control.issuePermit(new BigDecimal("1000"))).doesNotThrowAnyException();
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void latePartialCorrectionFillRefreshesRecoveryAllocationBeforeIndependentLookup() {
    broker.individualLotFills = true;
    broker.mirrorCapital = new BigDecimal("500000");
    broker.fillEveryPost = true;
    control.markReconciled();
    control.start();
    control.markFeedReady(true);
    control.shadowChecked(algorithms.current(), "BUY", true);
    control.shadowChecked(algorithms.current(), "SELL", true);
    control.confirmLiveAcceptance();
    control.enableAutomatic();
    clock.now = clock.now.plusSeconds(1);
    copies.accept(source("allocation-first", "allocation-first-order", Side.BUY, 10));
    trading.tick();
    broker.mirrorCapital = new BigDecimal("300000");
    control.recalculate();
    clock.now = clock.now.plusSeconds(1);
    copies.accept(source("allocation-second", "allocation-second-order", Side.BUY, 10));
    clock.now = clock.now.plusSeconds(1);
    copies.accept(source("allocation-sale", "allocation-sale-order", Side.SELL, 10));
    control.instrumentReconciled(
        "instrument", true, false, "synthetic confirmed recovery sequence");
    reconciliation.reconcile();
    recovery.recover();
    broker.partialNext = 6;
    trading.dispatchReady();
    var request = broker.sent;
    assertThat(request.side()).isEqualTo(Side.SELL);
    trading.apply(broker.evidence(request, OrderStatus.CANCELLED, 6), false);
    assertThat(copies.holdingAllocations())
        .extracting(HoldingAllocation.View::lots)
        .containsExactly(29L, 15L);
    trading.apply(
        OrderEvidenceFixtures.stream(
            request,
            OrderStatus.PARTIALLY_FILLED,
            6,
            0,
            4,
            null,
            "exchange-id",
            1,
            clock.instant()),
        false);
    var late = trade(request, "fill-" + request.requestId() + "-6", 1);
    trading.apply(late, false);
    trading.apply(late, false);
    assertThat(copies.holdingAllocations())
        .extracting(HoldingAllocation.View::lots)
        .containsExactly(28L, 15L);
    assertThat(copies.positions())
        .singleElement()
        .satisfies(p -> assertThat(p.copiedLots()).isEqualTo(43));
    broker.orders.put(request.requestId(), broker.evidence(request, OrderStatus.CANCELLED, 7));
    broker.bankLots = 43;
    int before = broker.orderReads;
    trading.reconcileOnly();
    assertThat(broker.orderReads).isGreaterThan(before);
    assertThat(broker.posts).isEqualTo(2);
  }

  private SourceExecution source(String trade, String order, Side side, long lots) {
    var event =
        new SourceExecution(
            "source",
            trade,
            order,
            "instrument",
            side,
            BigDecimal.valueOf(lots),
            new BigDecimal("100"),
            "RUB",
            clock.instant(),
            clock.instant());
    broker.historyExecutions.add(event);
    return event;
  }

  private OrderEvidence trade(OrderRequest request, String id, long pieces) {
    return trade(request, id, pieces, "exchange-id");
  }

  private OrderEvidence trade(OrderRequest request, String id, long pieces, String exchangeId) {
    return OrderEvidenceFixtures.trade(request, id, pieces, exchangeId, clock.instant());
  }

  @BeforeEach
  void reset() {
    CopyLifecycleIT.reset(db, broker, clock);
  }

  @Test
  void ownPendingObservationWithUnqualifiedInstrumentCannotReopenPersistenceReadiness() {
    var request = send(3);
    feed.mirrorPersistenceUnavailable();
    broker.instrumentLotSize = 0;
    try {
      assertThatThrownBy(() -> feed.mirrorOrder(state(request, OrderStatus.NEW, 0, 3, 0, null)))
          .isInstanceOf(RuntimeException.class);
      assertThatThrownBy(feed::mirrorRecovered).isInstanceOf(RuntimeException.class);
      assertThat(readiness.ready()).isFalse();
      assertThat(copies.intents())
          .singleElement()
          .satisfies(i -> assertThat(i.status()).isEqualTo("ACTIVE"));
    } finally {
      broker.instrumentLotSize = 10;
      feed.mirrorRecovered();
    }
  }

  @Test
  void streamBeforePostReplyCannotConsumeIndependentTimerAnchor() {
    broker.afterPostHook =
        () -> trading.apply(state(broker.sent, OrderStatus.NEW, 0, 3, 0, null), false);
    send(3);
    broker.afterPostHook = null;
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.deadlineReliable()).isTrue());
    clock.now = clock.now.plusSeconds(61);
    trading.reconcileOnly();
    assertThat(broker.cancels).isEqualTo(1);
  }

  @Test
  void streamTerminalAfterUnknownStillRequiresIndependentUnaryReconciliation() {
    broker.afterPostHook =
        () -> {
          throw new IllegalStateException("synthetic lost response");
        };
    var request = send(3);
    trading.apply(state(request, OrderStatus.CANCELLED, 0, 0, 3, null), false);
    int reads = broker.orderReads;
    broker.orders.put(request.requestId(), broker.evidence(request, OrderStatus.CANCELLED, 0));
    trading.reconcileOnly();
    assertThat(broker.orderReads).isGreaterThan(reads);
    assertThat(copies.journal(0, 200))
        .anyMatch(
            e ->
                e.category().equals("NOTIFICATION_ORDER_UNKNOWN")
                    && e.detail().contains("Неопределённость результата заявки снята"));
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("FINAL"));
    assertThat(broker.posts).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = OrderStatus.class,
      names = {"FILLED", "CANCELLED", "REJECTED"})
  void terminalStatusCannotReleaseReserveWithActiveRemainingQuantity(OrderStatus status) {
    var request = send(3);
    var reserve = copies.intents().getFirst().reservedMoney();
    trading.apply(state(request, status, 0, 3, 0, null), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("UNKNOWN");
              assertThat(i.reservedMoney()).isEqualByComparingTo(reserve);
              assertThat(i.executedLots()).isZero();
              assertThat(i.skippedLots()).isZero();
            });
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"instrument", "side", "volume", "missing-uuid"})
  void correlationRequiresCompleteConsistentAttemptIdentity(String changed) {
    var request = send(3);
    var altered =
        new OrderRequest(
            "mirror",
            changed.equals("missing-uuid") ? null : request.requestId(),
            changed.equals("instrument") ? "other-instrument" : request.instrumentId(),
            changed.equals("side") ? Side.SELL : request.side(),
            changed.equals("volume") ? 4 : 3,
            request.limitPrice());
    trading.apply(state(altered, OrderStatus.REJECTED, 0, 0, altered.lots(), 2), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status())
                  .isEqualTo(changed.equals("missing-uuid") ? "ACTIVE" : "UNKNOWN");
              assertThat(i.executedLots()).isZero();
              assertThat(i.skippedLots()).isZero();
              assertThat(i.reservedMoney()).isPositive();
            });
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void duplicateTerminalAndLateUnknownDoNotReopenOrNotifyTwice() {
    var request = send(3);
    var terminal = broker.evidence(request, OrderStatus.CANCELLED, 0);
    trading.apply(terminal, false);
    trading.apply(terminal, false);
    trading.apply(broker.evidence(request, OrderStatus.UNKNOWN, 0), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.skippedLots()).isEqualTo(3);
              assertThat(i.reservedMoney()).isPositive();
            });
    assertThat(
            copies.journal(Long.MAX_VALUE, 200).stream()
                .filter(e -> e.category().equals("ORDER_EVIDENCE_RECEIVED"))
                .count())
        .isEqualTo(4);
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void lostPostResponseAndNotFoundKeepReserveAndOnePostUntilIndependentTerminal() {
    broker.afterPostHook =
        () -> {
          throw new IllegalStateException("synthetic lost response");
        };
    var request = send(3);
    broker.orders.clear();
    for (int pass = 0; pass < 3; pass++) trading.tick();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("UNKNOWN");
              assertThat(i.reservedMoney()).isPositive();
              assertThat(i.skippedLots()).isZero();
            });
    control.pauseInstrument("instrument", "owner protective pause");
    var terminal = broker.evidence(request, OrderStatus.CANCELLED, 0);
    broker.orders.put(request.requestId(), terminal);
    trading.reconcileOnly();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("FINAL"));
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
    assertThat(control.status().permitLimit()).isNull();
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void foreignAndUnlinkedEventsDoNotApplyAndOwnContradictionKeepsFills() {
    var request = send(3);
    trading.apply(broker.evidence(request, OrderStatus.PARTIALLY_FILLED, 1), false);
    var foreign =
        new OrderRequest(
            "foreign", request.requestId(), "instrument", Side.BUY, 3, request.limitPrice());
    trading.apply(state(foreign, OrderStatus.REJECTED, 0, 0, 3, 2), false);
    var unlinked =
        new OrderRequest(
            "mirror", UUID.randomUUID(), "instrument", Side.BUY, 3, request.limitPrice());
    trading.apply(state(unlinked, OrderStatus.REJECTED, 0, 0, 3, 2), false);
    assertThat(control.instruments()).noneMatch(ControlService.InstrumentStatus::paused);
    var wrongSide =
        new OrderRequest(
            "mirror", request.requestId(), "instrument", Side.SELL, 3, request.limitPrice());
    trading.apply(state(wrongSide, OrderStatus.REJECTED, 0, 0, 3, 2), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("UNKNOWN");
              assertThat(i.executedLots()).isEqualTo(1);
              assertThat(i.skippedLots()).isZero();
              assertThat(i.reservedMoney()).isPositive();
            });
    assertThat(control.instruments())
        .singleElement()
        .satisfies(i -> assertThat(i.paused()).isTrue());
  }

  @Test
  void partialAfterCancelAndLateUniqueTradePreserveTerminalAndCorrectUnits() {
    var request = send(3);
    trading.apply(broker.evidence(request, OrderStatus.PARTIALLY_FILLED, 1), false);
    trading.apply(state(request, OrderStatus.PARTIALLY_FILLED, 1, 0, 2, 2), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("ACTIVE"));
    trading.apply(broker.evidence(request, OrderStatus.CANCELLED, 1), false);
    var raw =
        new OrderSdkEvidence(
            OrderSdkEvidence.Source.TRADES_STREAM,
            "1.51",
            "f04-a2-v1",
            null,
            "mirror",
            "exchange-id",
            null,
            "instrument",
            1,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            clock.instant(),
            null,
            null,
            null,
            List.of(
                new OrderSdkEvidence.TradeFact(
                    "late-unique", 10, new BigDecimal("100"), clock.instant())));
    var trade =
        new OrderEvidence(
            null,
            "mirror",
            null,
            "instrument",
            Side.BUY,
            0,
            0,
            OrderStatus.UNKNOWN,
            List.of(),
            clock.instant(),
            "mirror trade pieces",
            RejectionReason.NONE,
            null,
            null,
            raw);
    trading.apply(trade, false);
    trading.apply(trade, false);
    trading.apply(state(request, OrderStatus.PARTIALLY_FILLED, 1, 0, 2, 2), false);
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.executedLots()).isEqualTo(2);
              assertThat(i.skippedLots()).isEqualTo(1);
            });
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
  }

  @Test
  void lateCauseAndStateBeforeUnaryDoNotDuplicateFinalDecision() {
    broker.afterPostHook =
        () -> trading.apply(state(broker.sent, OrderStatus.REJECTED, 0, 0, 3, null), false);
    var request = send(3);
    broker.afterPostHook = null;
    trading.apply(state(request, OrderStatus.REJECTED, 0, 0, 3, 2), false);
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.status()).isEqualTo("FINAL");
              assertThat(i.skippedLots()).isEqualTo(3);
              assertThat(i.reservedMoney()).isPositive();
            });
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(copies.journal(0, 200))
        .anySatisfy(
            e -> {
              assertThat(e.category()).isEqualTo("ORDER_EVIDENCE_RECEIVED");
              assertThat(e.detail()).contains("\"causeValue\":2", "internal-id", "exchange-id");
            });
  }

  @Test
  void receiptFailurePreventsApplicationAndCommittedReceiptReplaysAfterDecisionFailure() {
    var request = send(3);
    var terminal = broker.evidence(request, OrderStatus.CANCELLED, 0);
    failJournal("ORDER_EVIDENCE_RECEIVED");
    try {
      assertThatThrownBy(() -> trading.apply(terminal, false)).isInstanceOf(RuntimeException.class);
    } finally {
      clearFailure();
    }
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("ACTIVE"));
    failJournal("ORDER_EVIDENCE_APPLIED");
    try {
      assertThatThrownBy(() -> trading.apply(terminal, false)).isInstanceOf(RuntimeException.class);
    } finally {
      clearFailure();
    }
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("ACTIVE"));
    trading.replayOrderEvidence();
    trading.replayOrderEvidence();
    assertThat(copies.intents())
        .singleElement()
        .satisfies(i -> assertThat(i.status()).isEqualTo("FINAL"));
    assertThat(count("NOTIFICATION_ORDER_FINAL_SKIP")).isEqualTo(1);
    assertThat(broker.posts).isEqualTo(1);
  }

  private long count(String category) {
    return copies.journal(0, 200).stream().filter(e -> e.category().equals(category)).count();
  }

  private void failJournal(String category) {
    db.execute(
        "create or replace function synthetic_order_write_failure() returns trigger language plpgsql as $$ begin if new.category='"
            + category
            + "' then raise exception 'synthetic evidence failure'; end if; return new; end $$");
    db.execute(
        "create trigger synthetic_order_write_failure before insert on journal_entry for each row execute function synthetic_order_write_failure()");
  }

  private void clearFailure() {
    db.execute("drop trigger if exists synthetic_order_write_failure on journal_entry");
    db.execute("drop function if exists synthetic_order_write_failure()");
  }

  private OrderEvidence state(
      OrderRequest request,
      OrderStatus status,
      long executed,
      long left,
      long cancelled,
      Integer cause) {
    return state(request, status, executed, left, cancelled, cause, "exchange-id");
  }

  private OrderEvidence state(
      OrderRequest request,
      OrderStatus status,
      long executed,
      long left,
      long cancelled,
      Integer cause,
      String exchangeId) {
    return OrderEvidenceFixtures.stream(
        request, status, executed, left, cancelled, cause, exchangeId, 10, clock.instant());
  }

  private OrderRequest send(long lots) {
    return send(lots, 10);
  }

  private OrderRequest send(long lots, int lotSize) {
    broker.instrumentLotSize = lotSize;
    broker.individualLotFills = true;
    control.markReconciled();
    control.start();
    control.markFeedReady(true);
    control.shadowChecked(algorithms.current(), "BUY", true);
    control.shadowChecked(algorithms.current(), "SELL", true);
    control.confirmLiveAcceptance(); // Synthetic fixture permits a multi-lot attempt; no live
    // acceptance is performed.
    clock.now = clock.now.plusSeconds(1);
    control.issuePermit(new BigDecimal("10000"));
    clock.now = clock.now.plusSeconds(1);
    broker.partialNext = 0;
    copies.accept(
        new SourceExecution(
            "source",
            "evidence-trade",
            "evidence-order",
            "instrument",
            Side.BUY,
            BigDecimal.valueOf(lots),
            new BigDecimal("100"),
            "RUB",
            clock.instant(),
            clock.instant()));
    trading.dispatchReady();
    return broker.sent;
  }
}
