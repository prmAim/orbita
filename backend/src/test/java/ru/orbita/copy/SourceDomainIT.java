package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
class SourceDomainIT {
  @Autowired CopyRepository copies;
  @Autowired TradingRepository trading;
  @Autowired AcceptanceRepository acceptance;
  @Autowired SourceFeedRepository feed;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate db;

  private SourceExecutionState sample() {
    var event = new SourceExecutionState();
    event.id = UUID.randomUUID().toString();
    event.accountId = "domain-" + event.id;
    event.tradeId = "trade-" + event.id;
    event.sourceOrderId = "order-" + event.id;
    event.instrumentId = "instrument-" + event.id;
    event.side = "BUY";
    event.lots = new BigDecimal("3.125");
    event.price = new BigDecimal("123.123456789");
    event.currency = "RUB";
    event.executedAt = Instant.parse("2026-11-29T10:11:12.123456Z");
    event.receivedAt = event.executedAt.plusSeconds(1);
    event.coefficient = new BigDecimal("0." + "1234567890".repeat(5));
    event.contribution = new BigDecimal("0." + "1234567890".repeat(10));
    event.ratioNumerator = new BigInteger("1234567890".repeat(19));
    event.ratioDenominator = new BigInteger("9876543210".repeat(19));
    event.newLots = 3;
    event.requiresRecovery = true;
    event.acceptedSequence = 7;
    event.receivedSequence = 9;
    return event;
  }

  @Test
  void allPropertiesAndNullableValuesRoundTripWithIdentityAndQueryFlush() {
    var expected = sample();
    var allocation = new HoldingAllocation(expected.id, expected.instrumentId, 3);
    tx.executeWithoutResult(
        _ -> {
          copies.addSourceExecution(expected);
          trading.addHoldingAllocation(allocation);
          expected.newLots = 4;
          allocation.lots = 4;
          assertThat(copies.execution(expected.id)).isSameAs(expected);
          assertThat(acceptance.execution(expected.id)).isSameAs(expected);
          assertThat(acceptance.acceptedPrefix(expected.accountId, expected.sourceOrderId, 8))
              .containsExactly(expected);
          assertThat(copies.holdingAllocations())
              .anySatisfy(a -> assertThat(a).isSameAs(allocation));
          assertThat(trading.allocation(expected.id)).isSameAs(allocation);
          assertThat(
                  db.queryForObject(
                      "select new_lots from source_execution where id=?", Long.class, expected.id))
              .isEqualTo(4L);
          assertThat(
                  db.queryForObject(
                      "select lots from holding_allocation where source_execution_id=?",
                      Long.class,
                      expected.id))
              .isEqualTo(4L);
        });
    var loaded = tx.execute(_ -> copies.execution(expected.id));
    assertThat(loaded)
        .usingRecursiveComparison()
        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
        .isEqualTo(expected);
    var held = tx.execute(_ -> trading.allocation(expected.id));
    assertThat(held).usingRecursiveComparison().isEqualTo(allocation);
    tx.executeWithoutResult(
        _ -> {
          var event = copies.execution(expected.id);
          event.executedAt = null;
          event.coefficient = null;
          event.contribution = null;
          event.ratioNumerator = null;
          event.ratioDenominator = null;
          assertThat(feed.pendingTimestampRecovery())
              .anySatisfy(e -> assertThat(e).isSameAs(event));
        });
    loaded = tx.execute(_ -> copies.execution(expected.id));
    assertThat(loaded.executedAt).isNull();
    assertThat(loaded.coefficient).isNull();
    assertThat(loaded.contribution).isNull();
    assertThat(loaded.ratioNumerator).isNull();
    assertThat(loaded.ratioDenominator).isNull();
  }

  @Test
  void sourceAndAllocationUpdatesAndNewRowsRollBackTogetherAfterFlush() {
    var existing = sample();
    var added = sample();
    tx.executeWithoutResult(
        _ -> {
          copies.addSourceExecution(existing);
          trading.addHoldingAllocation(
              new HoldingAllocation(existing.id, existing.instrumentId, 3));
        });
    tx.executeWithoutResult(
        status -> {
          copies.execution(existing.id).requiresRecovery = false;
          trading.allocation(existing.id).lots = 1;
          copies.addSourceExecution(added);
          trading.addHoldingAllocation(new HoldingAllocation(added.id, added.instrumentId, 2));
          copies.pendingExecutions();
          copies.holdingAllocations();
          assertThat(
                  db.queryForObject(
                      "select requires_recovery from source_execution where id=?",
                      Boolean.class,
                      existing.id))
              .isFalse();
          assertThat(
                  db.queryForObject(
                      "select lots from holding_allocation where source_execution_id=?",
                      Long.class,
                      existing.id))
              .isOne();
          status.setRollbackOnly();
        });
    assertThat(
            db.queryForObject(
                "select requires_recovery from source_execution where id=?",
                Boolean.class,
                existing.id))
        .isTrue();
    assertThat(
            db.queryForObject(
                "select lots from holding_allocation where source_execution_id=?",
                Long.class,
                existing.id))
        .isEqualTo(3L);
    assertThat(
            db.queryForObject(
                "select count(*) from source_execution where id=?", Long.class, added.id))
        .isZero();
    assertThat(
            db.queryForObject(
                "select count(*) from holding_allocation where source_execution_id=?",
                Long.class,
                added.id))
        .isZero();
  }

  @Test
  void deletionFlushAllowsReplacementWithSameUniqueKeyAndOuterRollbackRestoresOriginal() {
    var original = sample();
    var replacement = sample();
    replacement.accountId = original.accountId;
    replacement.tradeId = original.tradeId;
    tx.executeWithoutResult(_ -> copies.addSourceExecution(original));
    tx.executeWithoutResult(
        status -> {
          copies.removeExecutionAndFlush(copies.execution(original.id));
          assertThat(
                  db.queryForObject(
                      "select count(*) from source_execution where id=?", Long.class, original.id))
              .isZero();
          copies.addSourceExecution(replacement);
          copies.pendingExecutions();
          assertThat(
                  db.queryForObject(
                      "select id from source_execution where account_id=? and trade_id=?",
                      String.class,
                      original.accountId,
                      original.tradeId))
              .isEqualTo(replacement.id);
          status.setRollbackOnly();
        });
    assertThat(
            db.queryForObject(
                "select id from source_execution where account_id=? and trade_id=?",
                String.class,
                original.accountId,
                original.tradeId))
        .isEqualTo(original.id);
    tx.executeWithoutResult(
        _ -> {
          copies.removeExecutionAndFlush(copies.execution(original.id));
          copies.addSourceExecution(replacement);
        });
    assertThat(
            db.queryForObject(
                "select id from source_execution where account_id=? and trade_id=?",
                String.class,
                original.accountId,
                original.tradeId))
        .isEqualTo(replacement.id);
  }

  @Test
  void accountTradeUniquenessStillRejectsDuplicateWithoutDeletingOriginal() {
    var original = sample();
    var duplicate = sample();
    duplicate.accountId = original.accountId;
    duplicate.tradeId = original.tradeId;
    tx.executeWithoutResult(_ -> copies.addSourceExecution(original));
    assertThatThrownBy(() -> tx.executeWithoutResult(_ -> copies.addSourceExecution(duplicate)))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    assertThat(
            db.queryForObject(
                "select count(*) from source_execution where account_id=? and trade_id=?",
                Long.class,
                original.accountId,
                original.tradeId))
        .isOne();
  }
}
