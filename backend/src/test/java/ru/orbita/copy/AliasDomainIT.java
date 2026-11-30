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
class AliasDomainIT {
  @Autowired CopyRepository copies;
  @Autowired TransactionTemplate tx;
  @Autowired EntityManager em;

  private SourceExecutionState source(String account) {
    var e = new SourceExecutionState();
    e.id = UUID.randomUUID().toString();
    e.accountId = account;
    e.tradeId = e.id;
    e.sourceOrderId = e.id;
    e.instrumentId = e.id;
    e.side = "BUY";
    e.currency = "RUB";
    e.lots = BigDecimal.ONE;
    e.price = BigDecimal.TEN;
    e.executedAt = Instant.parse("2026-11-29T12:34:56.123456Z");
    e.receivedAt = e.executedAt;
    tx.executeWithoutResult(_ -> copies.addSourceExecution(e));
    return e;
  }

  private SourceExecutionAlias alias(SourceExecutionState source, String alias) {
    return new SourceExecutionAlias(
        source.accountId, alias, source.tradeId, source.tradeId, "a".repeat(64));
  }

  @Test
  void compositeKeyIdentityAccountIsolationAndDirtyChecking() {
    var first = source(UUID.randomUUID().toString());
    var second = source(UUID.randomUUID().toString());
    var a = alias(first, "same-trade");
    var b = alias(second, "same-trade");
    tx.executeWithoutResult(
        _ -> {
          copies.addSourceExecutionAlias(a);
          copies.addSourceExecutionAlias(b);
          a.fingerprint = "b".repeat(64);
          a.canonicalTradeId = "canonical";
          assertThat(copies.alias(new SourceExecutionAliasId(first.accountId, "same-trade")))
              .isSameAs(a);
          assertThat(copies.alias(new SourceExecutionAliasId(second.accountId, "same-trade")))
              .isSameAs(b);
          assertThat(copies.aliasTargets(first.accountId, "canonical"))
              .containsExactly(first.tradeId);
        });
    var loaded = tx.execute(_ -> copies.alias(a.id));
    assertThat(loaded).usingRecursiveComparison().isEqualTo(a);
    loaded = tx.execute(_ -> copies.alias(b.id));
    assertThat(loaded).usingRecursiveComparison().isEqualTo(b);
    assertThat(
            tx.<SourceExecutionAlias>execute(
                _ -> copies.alias(new SourceExecutionAliasId(first.accountId, "missing"))))
        .isNull();
  }

  @Test
  void updatesAndInsertRollbackTogether() {
    var source = source(UUID.randomUUID().toString());
    var a = alias(source, "existing");
    var b = alias(source, "added");
    tx.executeWithoutResult(_ -> copies.addSourceExecutionAlias(a));
    tx.executeWithoutResult(
        status -> {
          copies.alias(a.id).fingerprint = "c".repeat(64);
          copies.addSourceExecutionAlias(b);
          em.flush();
          status.setRollbackOnly();
        });
    var loaded = tx.execute(_ -> copies.alias(a.id));
    assertThat(loaded.fingerprint).isEqualTo(a.fingerprint);
    assertThat(tx.<SourceExecutionAlias>execute(_ -> copies.alias(b.id))).isNull();
  }

  @Test
  void compositePrimaryKeyRejectsDuplicates() {
    var source = source(UUID.randomUUID().toString());
    var a = alias(source, "duplicate");
    tx.executeWithoutResult(_ -> copies.addSourceExecutionAlias(a));
    assertThatThrownBy(
            () ->
                tx.executeWithoutResult(
                    _ -> copies.addSourceExecutionAlias(alias(source, "duplicate"))))
        .isInstanceOf(DataIntegrityViolationException.class);
    var loaded = tx.execute(_ -> copies.alias(a.id));
    assertThat(loaded).usingRecursiveComparison().isEqualTo(a);
  }

  @Test
  void sourceDeletionCascadesToAliasAndRollsBackWithSource() {
    var source = source(UUID.randomUUID().toString());
    var a = alias(source, "cascade");
    tx.executeWithoutResult(_ -> copies.addSourceExecutionAlias(a));
    tx.executeWithoutResult(
        status -> {
          copies.removeExecutionAndFlush(copies.execution(source.id));
          assertThat(copies.alias(a.id)).isNull();
          status.setRollbackOnly();
        });
    assertThat(tx.<SourceExecutionAlias>execute(_ -> copies.alias(a.id))).isNotNull();
    tx.executeWithoutResult(_ -> copies.removeExecutionAndFlush(copies.execution(source.id)));
    assertThat(tx.<SourceExecutionAlias>execute(_ -> copies.alias(a.id))).isNull();
  }
}
