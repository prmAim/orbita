package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "orbita.source-account=source",
      "orbita.mirror-account=mirror",
      "orbita.margin-disabled-confirmed=true",
      "orbita.worker.enabled=false"
    })
@Import(CopyLifecycleIT.Fixture.class)
class FillShadowDomainIT {
  @Autowired CopyRepository copies;
  @Autowired TradingRepository trading;
  @Autowired AcceptanceRepository acceptance;
  @Autowired ManualReconciliationRepository manual;
  @Autowired TransactionTemplate tx;
  @Autowired EntityManager em;

  private record Sample(BrokerFill fill, ShadowCheck check) {}

  private Sample sample() {
    var event = new SourceExecutionState();
    event.id = UUID.randomUUID().toString();
    event.accountId = "fill-" + event.id;
    event.tradeId = event.id;
    event.sourceOrderId = event.id;
    event.instrumentId = event.id;
    event.side = "BUY";
    event.currency = "RUB";
    event.lots = BigDecimal.TEN;
    event.price = new BigDecimal("123.123456789");
    event.executedAt = Instant.parse("2026-11-29T12:34:56.123456Z");
    event.receivedAt = event.executedAt;
    var intent =
        CopyIntent.fromExecution(
            new CopyIntent.Execution(
                event.id,
                event.instrumentId,
                event.sourceOrderId,
                event.side,
                event.currency,
                event.price,
                event.executedAt,
                1),
            10,
            event.receivedAt);
    tx.executeWithoutResult(
        _ -> {
          copies.addSourceExecution(event);
          copies.addCopyIntent(intent);
        });
    var fill = new BrokerFill();
    fill.id = UUID.randomUUID().toString();
    fill.intentId = intent.id;
    fill.tradeId = fill.id;
    fill.lots = new BigDecimal("1.123456789");
    fill.price = event.price;
    fill.currency = "RUB";
    fill.executedAt = event.executedAt;
    var check = new ShadowCheck();
    check.id = UUID.randomUUID();
    check.executionId = event.id;
    check.algorithmVersion = "domain-test";
    check.side = "BUY";
    check.checkedAt = Instant.parse("2099-01-01T00:00:00.123456Z");
    check.executionMatches = true;
    check.calculationMatches = true;
    check.detail = "Проверка\nподробности";
    check.independentHistory = "history\n" + event.id;
    check.replayContribution = new BigDecimal("0." + "1234567890".repeat(10));
    check.replayNewLots = 3L;
    return new Sample(fill, check);
  }

  private ShadowCheck readCheck(UUID id) {
    return acceptance.recentChecks().stream().filter(c -> c.id.equals(id)).findFirst().orElse(null);
  }

  @Test
  void roundTripIdentityQueryFlushAndNullableShadowEvidence() {
    var sample = sample();
    var fill = sample.fill();
    var check = sample.check();
    tx.executeWithoutResult(
        _ -> {
          trading.addBrokerFill(fill);
          acceptance.addCheck(check);
          fill.price = new BigDecimal("456.987654321");
          check.detail += " after persist";
          assertThat(trading.fill(fill.id)).isSameAs(fill);
          var fills = trading.fills(fill.intentId);
          assertThat(fills).containsExactly(fill);
          fills.clear();
          assertThat(manual.recordedFills(fill.tradeId)).isEqualTo(1);
          assertThat(readCheck(check.id)).isSameAs(check);
          assertThat(acceptance.successfulChecks(check.executionId, check.algorithmVersion))
              .isEqualTo(1);
          assertThat(acceptance.savedHistory(check.executionId))
              .isEqualTo(check.independentHistory);
        });
    var loaded = tx.execute(_ -> trading.fill(fill.id));
    assertThat(loaded)
        .usingRecursiveComparison()
        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .isEqualTo(fill);
    var shadow = tx.execute(_ -> readCheck(check.id));
    assertThat(shadow)
        .usingRecursiveComparison()
        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .isEqualTo(check);
    assertThat(shadow.view()).isEqualTo(check.view());
    tx.executeWithoutResult(
        _ -> {
          var c = readCheck(check.id);
          c.independentHistory = null;
          c.replayContribution = null;
          c.replayNewLots = null;
          c.calculationMatches = false;
          assertThat(acceptance.successfulChecks(c.executionId, c.algorithmVersion)).isZero();
          assertThat(acceptance.savedHistory(c.executionId)).isNull();
        });
    shadow = tx.execute(_ -> readCheck(check.id));
    assertThat(shadow.replayContribution).isNull();
    assertThat(shadow.replayNewLots).isNull();
  }

  @Test
  void updatesAndNewRowsRollBackTogether() {
    var sample = sample();
    var added = sample();
    tx.executeWithoutResult(
        _ -> {
          trading.addBrokerFill(sample.fill());
          acceptance.addCheck(sample.check());
        });
    tx.executeWithoutResult(
        status -> {
          trading.fill(sample.fill().id).price = BigDecimal.ONE;
          readCheck(sample.check().id).detail = "rollback";
          trading.addBrokerFill(added.fill());
          acceptance.addCheck(added.check());
          em.flush();
          status.setRollbackOnly();
        });
    var fill = tx.execute(_ -> trading.fill(sample.fill().id));
    assertThat(fill.price).isEqualByComparingTo(sample.fill().price);
    var check = tx.execute(_ -> readCheck(sample.check().id));
    assertThat(check.detail).isEqualTo(sample.check().detail);
    assertThat(tx.<BrokerFill>execute(_ -> trading.fill(added.fill().id))).isNull();
    assertThat(tx.<ShadowCheck>execute(_ -> readCheck(added.check().id))).isNull();
  }

  @Test
  void duplicateIntentTradeRejectedAndOriginalRetained() {
    var sample = sample();
    var fill = sample.fill();
    tx.executeWithoutResult(_ -> trading.addBrokerFill(fill));
    var duplicate = new BrokerFill();
    duplicate.id = UUID.randomUUID().toString();
    duplicate.intentId = fill.intentId;
    duplicate.tradeId = fill.tradeId;
    duplicate.lots = fill.lots;
    duplicate.price = fill.price;
    duplicate.currency = fill.currency;
    duplicate.executedAt = fill.executedAt;
    assertThatThrownBy(() -> tx.executeWithoutResult(_ -> trading.addBrokerFill(duplicate)))
        .isInstanceOf(DataIntegrityViolationException.class);
    var loaded = tx.execute(_ -> trading.fills(fill.intentId));
    assertThat(loaded).hasSize(1);
    assertThat(loaded.getFirst().id).isEqualTo(fill.id);
  }
}
