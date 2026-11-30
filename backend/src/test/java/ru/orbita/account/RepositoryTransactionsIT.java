package ru.orbita.account;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ru.orbita.operations.MigrationRepository;

@SpringBootTest(
    properties = {
      "orbita.worker.enabled=false",
      "orbita.account-read.enabled=false",
      "orbita.backup.enabled=false"
    })
@Import(RepositoryTransactionsIT.Fixture.class)
class RepositoryTransactionsIT {
  @Autowired AccountReadRepository reads;
  @Autowired AccountLedgerRepository ledger;
  @Autowired MigrationRepository migration;
  @Autowired PlatformTransactionManager manager;
  @Autowired JdbcTemplate db;
  @Autowired jakarta.persistence.EntityManager em;
  @Autowired ru.orbita.operations.MigrationService migrationService;

  @Test
  void jsonReadsKeepPrecisionLiteralSearchHiddenDocumentsAndMaximumPage() {
    String account = UUID.randomUUID().toString();
    var at = Instant.parse("2026-11-30T12:00:00Z");
    var value =
        Map.of(
            "id",
            "one",
            "ticker",
            "A%_Б",
            "lots",
            "9007199254740993",
            "nested",
            Map.of("decimal", "12345678901234567890.123456789"));
    transaction()
        .executeWithoutResult(
            status -> {
              reads.lock(account);
              reads.save(account, "ASSET", "one", value, at, true);
              reads.save(account, "ASSET", "two", Map.of("id", "two", "ticker", "AB"), at, true);
            });
    assertThat(reads.exact(account, "ASSET", "one")).isEqualTo(value);
    assertThat(reads.documents(account, "ASSET"))
        .extracting(AccountReadRepository.Document::id)
        .containsExactly("one", "two");
    var literal = reads.page(account, "ASSET", AccountQuery.parse(Map.of("q", "%_")));
    assertThat(literal.total()).isEqualTo(1);
    assertThat(literal.items()).containsExactly(value);
    var last =
        reads.page(account, "ASSET", AccountQuery.parse(Map.of("page", "1000000", "size", "100")));
    assertThat(last.total()).isEqualTo(2);
    assertThat(last.items()).isEmpty();
    transaction().executeWithoutResult(status -> reads.hide(account, "ASSET", "one"));
    assertThat(reads.exact(account, "ASSET", "one")).isEqualTo(value);
    assertThat(reads.page(account, "ASSET", AccountQuery.defaults()).total()).isEqualTo(1);
    assertThat(reads.savedAccounts()).contains(account).isSorted();
    transaction().executeWithoutResult(status -> reads.hide(account, "ASSET"));
    assertThat(reads.page(account, "ASSET", AccountQuery.defaults()).items()).isEmpty();
  }

  @Test
  void scalarReadsDoNotFlushPendingJournalAndStreamFailureDoesNotLeakResources() {
    db.update(
        "insert into journal_entry(occurred_at,category,detail) values(now(),'DAO_STREAM','committed fixture')");
    transaction()
        .executeWithoutResult(
            status -> {
              long before = migration.journalBoundary();
              var entry =
                  new ru.orbita.journal.JournalEntry(Instant.now(), "DAO_PENDING", null, "pending");
              em.persist(new ru.orbita.journal.persistence.JournalEntryEntity(entry));
              assertThat(migration.journalBoundary()).isEqualTo(before);
              assertThat(ledger.journal(entry.getId())).isEmpty();
              assertThatThrownBy(
                      () ->
                          migration.visitJournal(
                              before,
                              row -> {
                                throw new IllegalStateException("visitor");
                              }))
                  .isInstanceOf(org.springframework.dao.InvalidDataAccessApiUsageException.class)
                  .hasRootCauseInstanceOf(IllegalStateException.class)
                  .hasMessage("visitor");
              assertThat(migration.journalBoundary()).isEqualTo(before);
              status.setRollbackOnly();
            });
  }

  @Test
  void comparisonCommitsItsProofAfterReadOnlySnapshotWithoutCallerTransaction() {
    var at = Instant.parse("2026-11-30T12:00:00Z");
    var manifest =
        new ru.orbita.operations.MigrationService.Manifest(
            1,
            "missing-execution",
            "a".repeat(64),
            0,
            "b".repeat(64),
            "c".repeat(64),
            "d".repeat(64),
            "e".repeat(64),
            at);
    var proof = migrationService.compare(manifest);
    assertThat(migration.verifications())
        .anyMatch(row -> row.id().equals(proof.id()) && row.detail().equals(proof.detail()));
    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
  }

  private TransactionTemplate transaction() {
    var tx = new TransactionTemplate(manager);
    tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    return tx;
  }

  @Test
  void allWritesJoinTheApplicationTransactionAndRollbackTogether() {
    String account = UUID.randomUUID().toString();
    var at = Instant.parse("2026-11-28T12:00:00Z");
    var proof =
        new MigrationRepository.VerificationRecord(
            UUID.randomUUID(), at, "a".repeat(64), true, false, false, false, "synthetic rollback");
    assertThatThrownBy(
            () ->
                transaction()
                    .executeWithoutResult(
                        status -> {
                          reads.lock(account);
                          reads.save(
                              account,
                              "ASSET",
                              "asset",
                              Map.of("id", "asset", "lots", "9007199254740993"),
                              at,
                              true);
                          reads.saveRevision(account, "synthetic");
                          reads.freshness(
                              account, "assets", "FRESH", at, at, null, null, true, "synthetic");
                          migration.saveVerification("synthetic", proof);
                          throw new IllegalStateException("abort synthetic transaction");
                        }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("abort synthetic transaction");
    assertThat(reads.documents(account, "ASSET")).isEmpty();
    assertThat(reads.revision(account)).isEmpty();
    assertThat(((Map<?, ?>) reads.freshness(account, at).get("assets")).get("status"))
        .isEqualTo("NEVER");
    assertThat(migration.verifications()).noneMatch(row -> row.id().equals(proof.id()));
    transaction()
        .executeWithoutResult(
            status -> {
              reads.lock(account);
              reads.saveRevision(account, "committed");
            });
    assertThat(reads.revision(account)).contains("committed");
  }

  @Test
  void ledgerAndMigrationShareTheSameRepeatableReadSnapshot() throws Exception {
    var tx = transaction();
    tx.setReadOnly(true);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      tx.executeWithoutResult(
          status -> {
            long boundary = migration.journalBoundary();
            String revision = ledger.localRevision();
            long inserted;
            try {
              inserted =
                  executor
                      .submit(
                          () ->
                              db.queryForObject(
                                  "insert into journal_entry(occurred_at,category,instrument,detail) values(now(),'DAO_TEST',null,'concurrent') returning id",
                                  Long.class))
                      .get(5, TimeUnit.SECONDS);
            } catch (Exception failure) {
              throw new IllegalStateException(failure);
            }
            assertThat(inserted).isGreaterThan(boundary);
            assertThat(migration.journalBoundary()).isEqualTo(boundary);
            assertThat(ledger.localRevision()).isEqualTo(revision);
            assertThat(ledger.journal(inserted)).isEmpty();
            var ids = new ArrayList<Long>();
            migration.visitJournal(
                inserted,
                entry -> {
                  assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                      .isTrue();
                  assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly())
                      .isTrue();
                  ids.add(entry.id());
                });
            assertThat(ids).doesNotContain(inserted);
          });
    }
    assertThat(ledger.journal(migration.journalBoundary())).isPresent();
  }

  @Test
  void accountLockSerializesOnlyTheSameAccountAndIsReleasedOnCommit() throws Exception {
    String account = UUID.randomUUID().toString();
    var held = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var attempting = new CountDownLatch(1);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          executor.submit(
              () ->
                  transaction()
                      .executeWithoutResult(
                          status -> {
                            reads.lock(account);
                            held.countDown();
                            try {
                              if (!release.await(5, TimeUnit.SECONDS))
                                throw new IllegalStateException("release timeout");
                            } catch (InterruptedException interrupted) {
                              Thread.currentThread().interrupt();
                              throw new IllegalStateException(interrupted);
                            }
                          }));
      try {
        assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
        var second =
            executor.submit(
                () ->
                    transaction()
                        .executeWithoutResult(
                            status -> {
                              attempting.countDown();
                              reads.lock(account);
                              reads.saveRevision(account, "after-first");
                            }));
        assertThat(attempting.await(5, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> second.get(200, TimeUnit.MILLISECONDS))
            .isInstanceOf(TimeoutException.class);
        executor
            .submit(
                () -> transaction().executeWithoutResult(status -> reads.lock(account + "-other")))
            .get(5, TimeUnit.SECONDS);
        release.countDown();
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        assertThat(reads.revision(account)).contains("after-first");
      } finally {
        release.countDown();
      }
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Fixture {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17.11-alpine");
    }
  }
}
