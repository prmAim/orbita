package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "orbita.source-account=source",
      "orbita.mirror-account=mirror",
      "orbita.margin-disabled-confirmed=true",
      "orbita.worker.enabled=false"
    })
@Import(CopyLifecycleIT.Fixture.class)
class CopyDomainIT {
  @Autowired CopyRepository copies;
  @Autowired TradingRepository trading;
  @Autowired ReconciliationRepository reconciliation;
  @Autowired PositionRecoveryRepository recovery;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate db;

  private CopyIntent sample() {
    var intent = new CopyIntent();
    try {
      for (var field : CopyIntent.class.getDeclaredFields()) {
        field.setAccessible(true);
        Object value =
            switch (field.getType().getName()) {
              case "java.lang.String" -> "domain-" + field.getName() + "-" + UUID.randomUUID();
              case "boolean" -> true;
              case "long" -> 2L;
              case "java.math.BigDecimal" -> new BigDecimal("123.125");
              case "java.time.Instant" -> Instant.parse("2026-11-29T10:11:12.123456Z");
              case "java.util.UUID" -> UUID.randomUUID();
              default -> throw new AssertionError("Add sample for " + field);
            };
        field.set(intent, value);
      }
    } catch (IllegalAccessException e) {
      throw new AssertionError(e);
    }
    intent.lots = 20;
    intent.retryOf = intent.id; // A self-reference exercises the nullable FK mapping on insert.
    return intent;
  }

  private void insert(CopyIntent intent) {
    var source = new SourceExecutionState();
    source.id = intent.executionId;
    source.accountId = "source";
    source.tradeId = UUID.randomUUID().toString();
    source.sourceOrderId = intent.sourceOrderId;
    source.instrumentId = intent.instrumentId;
    source.side = "BUY";
    source.currency = "RUB";
    source.lots = BigDecimal.valueOf(20);
    source.price = intent.referencePrice;
    source.executedAt = intent.executedAt;
    source.receivedAt = intent.createdAt;
    copies.addSourceExecution(source);
    copies.addCopyIntent(intent);
  }

  @Test
  void allIntentAndPositionPropertiesRoundTripWithIdentityAcrossAdaptersAndQueryFlush() {
    var expected = sample();
    var position = new MirrorPosition(expected.instrumentId);
    position.copiedLots = 7;
    position.manualLots = 2;
    position.brokerLots = new BigDecimal("9.125");
    position.brokerReadAt = expected.createdAt;
    position.brokerInventoryQualified = true;
    tx.executeWithoutResult(
        _ -> {
          insert(expected);
          trading.addMirrorPosition(position);
          expected.reason = "after-persist";
          assertThat(trading.intent(expected.id)).isSameAs(expected);
          assertThat(reconciliation.intent(expected.id)).isSameAs(expected);
          assertThat(recovery.position(position.instrumentId)).isSameAs(position);
          assertThat(trading.lockPosition(position.instrumentId)).isSameAs(position);
          var cycle = recovery.cycleIntents(java.util.List.of(expected.executionId));
          assertThat(cycle).containsExactly(expected);
          cycle.add(new CopyIntent()); // Existing recovery algorithm needs a mutable list.
          assertThat(
                  db.queryForObject(
                      "select reason from copy_intent where id=?", String.class, expected.id))
              .isEqualTo("after-persist");
        });
    var loaded = tx.execute(_ -> trading.intent(expected.id));
    assertThat(loaded)
        .usingRecursiveComparison()
        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .isEqualTo(expected);
    var loadedPosition = tx.execute(_ -> reconciliation.position(position.instrumentId));
    assertThat(loadedPosition)
        .usingRecursiveComparison()
        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .isEqualTo(position);
    tx.executeWithoutResult(
        _ -> {
          var intent = trading.lockIntent(expected.id);
          intent.reason = null;
          intent.deadline = null;
          intent.buyPrincipalPerLot = null;
          intent.retryOf = null;
          intent.actualCommission = null;
          var current = trading.lockPosition(position.instrumentId);
          current.brokerLots = null;
          current.brokerReadAt = null;
        });
    loaded = tx.execute(_ -> trading.intent(expected.id));
    assertThat(loaded.reason).isNull();
    assertThat(loaded.deadline).isNull();
    assertThat(loaded.buyPrincipalPerLot).isNull();
    assertThat(loaded.retryOf).isNull();
    assertThat(loaded.actualCommission).isNull();
    loadedPosition = tx.execute(_ -> reconciliation.position(position.instrumentId));
    assertThat(loadedPosition.brokerLots).isNull();
    assertThat(loadedPosition.brokerReadAt).isNull();
    assertThat(
            db.queryForObject(
                "select version from copy_intent where id=?", Long.class, expected.id))
        .isPositive();
    assertThat(
            db.queryForObject(
                "select version from mirror_position where instrument_id=?",
                Long.class,
                position.instrumentId))
        .isPositive();
  }

  @Test
  void rollbackAfterQueryFlushRevertsBothDomainChangesAndNewRows() {
    var existing = sample();
    tx.executeWithoutResult(
        _ -> {
          insert(existing);
          trading.addMirrorPosition(new MirrorPosition(existing.instrumentId));
        });
    var added = sample();
    tx.executeWithoutResult(
        status -> {
          trading.lockIntent(existing.id).reason = "rolled-back";
          trading.lockPosition(existing.instrumentId).copiedLots = 99;
          insert(added);
          trading.addMirrorPosition(new MirrorPosition(added.instrumentId));
          copies.recentIntents();
          copies.positions();
          assertThat(
                  db.queryForObject(
                      "select reason from copy_intent where id=?", String.class, existing.id))
              .isEqualTo("rolled-back");
          status.setRollbackOnly();
        });
    var loaded = tx.execute(_ -> trading.intent(existing.id));
    assertThat(loaded.reason).isEqualTo(existing.reason);
    assertThat(
            db.queryForObject(
                "select copied_lots from mirror_position where instrument_id=?",
                Long.class,
                existing.instrumentId))
        .isZero();
    assertThat(
            db.queryForObject(
                "select count(*) from copy_intent where id=?", Integer.class, added.id))
        .isZero();
    assertThat(
            db.queryForObject(
                "select count(*) from mirror_position where instrument_id=?",
                Integer.class,
                added.instrumentId))
        .isZero();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void pessimisticLocksBlockCompetingDomainChangesUntilCommit(boolean position) throws Exception {
    var intent = sample();
    tx.executeWithoutResult(
        _ -> {
          insert(intent);
          trading.addMirrorPosition(new MirrorPosition(intent.instrumentId));
        });
    try (var executor = Executors.newSingleThreadExecutor()) {
      var started = new CountDownLatch(1);
      var future =
          tx.execute(
              _ -> {
                if (position) trading.lockPosition(intent.instrumentId).copiedLots = 7;
                else trading.lockIntent(intent.id).requestedLots = 7;
                var waiting =
                    executor.submit(
                        () ->
                            tx.execute(
                                ignored -> {
                                  started.countDown();
                                  return position
                                      ? trading.lockPosition(intent.instrumentId).copiedLots
                                      : trading.lockIntent(intent.id).requestedLots;
                                }));
                try {
                  assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                  assertThatThrownBy(() -> waiting.get(200, TimeUnit.MILLISECONDS))
                      .isInstanceOf(TimeoutException.class);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  throw new AssertionError(e);
                }
                return waiting;
              });
      assertThat(future.get(10, TimeUnit.SECONDS)).isEqualTo(7L);
    }
  }
}
