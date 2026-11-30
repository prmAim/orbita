package ru.orbita.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ru.orbita.broker.BrokerGateway.CapitalEvidence;
import ru.orbita.notifications.NotificationPublisher;

@SpringBootTest(
    properties = {
      "orbita.worker.enabled=false",
      "orbita.account-read.enabled=false",
      "orbita.backup.enabled=false",
      "orbita.telegram.enabled=false"
    })
@Import(ControlRepositoryTransactionsIT.Fixture.class)
class ControlRepositoryTransactionsIT {
  @Autowired ControlRepository controls;
  @Autowired CapitalCandidateService candidates;
  @Autowired CapitalCandidateRepository candidateRows;
  @Autowired NotificationPublisher notifications;
  @Autowired TransactionTemplate transactions;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;

  @Test
  void candidateQualificationChecksGenerationProcessAndStatusAndKeepsExactBounds() {
    UUID id = UUID.randomUUID(), process = UUID.randomUUID();
    Instant at = Instant.parse("2026-11-30T12:00:00.123456789Z");
    var numerator = new java.math.BigInteger("1234567890123456789012345678901234567890");
    var denominator = new java.math.BigInteger("9999999999999999999999999999999999999999");
    var values =
        new CapitalCandidateRepository.Values(
            new BigDecimal("0.123456789012345678901234567890123456789"), numerator, denominator);
    var confirmation =
        new CapitalCandidateRepository.Confirmation(123L, at, at.minusNanos(7), at.plusNanos(9));
    transactions.executeWithoutResult(
        status -> {
          candidateRows.insert(
              new CapitalCandidateRepository.Candidate(
                  id,
                  17,
                  "MANUAL",
                  process,
                  new BigDecimal("9007199254740993.123456789"),
                  BigDecimal.ONE,
                  values,
                  at,
                  11,
                  12,
                  13));
          assertThat(candidateRows.qualify(id, 18, process, confirmation)).isZero();
          assertThat(candidateRows.qualify(id, 17, UUID.randomUUID(), confirmation)).isZero();
          assertThat(candidateRows.accepted(id)).isEmpty();
          assertThat(candidateRows.qualify(id, 17, process, confirmation)).isEqualTo(1);
          assertThat(candidateRows.qualify(id, 17, process, confirmation)).isZero();
          candidateRows.reject(id, "must not overwrite qualification");
        });
    var accepted = candidateRows.accepted(id).orElseThrow();
    assertThat(accepted.coefficient()).isEqualByComparingTo(values.coefficient());
    assertThat(accepted.numerator()).isEqualTo(numerator);
    assertThat(accepted.denominator()).isEqualTo(denominator);
    assertThat(
            db.queryForObject(
                "select persistence_earliest_nano from capital_candidate where id=?",
                Integer.class,
                id))
        .isEqualTo(at.minusNanos(7).getNano());
    assertThat(
            db.queryForObject(
                "select persistence_latest_nano from capital_candidate where id=?",
                Integer.class,
                id))
        .isEqualTo(at.plusNanos(9).getNano());
    assertThat(
            db.queryForObject(
                "select created_at is not null from capital_candidate where id=?",
                Boolean.class,
                id))
        .isTrue();
  }

  @Test
  void domainPropertiesRoundTripThroughExistingSchemaAndKeepTransactionIdentity() throws Exception {
    var original = transactions.execute(_ -> controls.find());
    var expected = new ControlState();
    // Exercise every domain property, including nullable timestamps, UUIDs and exact numerics.
    for (var field : ControlState.class.getDeclaredFields()) {
      field.setAccessible(true);
      Object value =
          switch (field.getType().getName()) {
            case "java.lang.String" -> "domain-" + field.getName();
            case "boolean" -> true;
            case "long" -> 19L;
            case "int" -> 3;
            case "java.lang.Long" -> 23L;
            case "java.math.BigDecimal" -> new BigDecimal("123.125");
            case "java.math.BigInteger" ->
                new java.math.BigInteger("123456789012345678901234567890");
            case "java.time.Instant" -> Instant.parse("2026-11-29T10:11:12.123456Z");
            case "java.time.LocalDate" -> java.time.LocalDate.of(2026, 11, 29);
            case "java.util.UUID" -> UUID.randomUUID();
            default -> throw new AssertionError("Add round-trip sample for " + field);
          };
      field.set(expected, value);
    }
    long now = System.nanoTime();
    Instant at = clock.instant();
    candidates.stage(
        new ControlService.Attempt(
            expected.activeCapitalCandidateId, expected.generation, "MANUAL", now, now, now, at),
        new CapitalEvidence("source", new BigDecimal("3"), at, at, true, "synthetic"),
        new CapitalEvidence("mirror", BigDecimal.ONE, at, at, true, "synthetic"));
    long before = db.queryForObject("select version from control_state where id=1", Long.class);
    try {
      transactions.executeWithoutResult(
          _ -> {
            var state = controls.lock();
            copyDomain(expected, state);
            assertThat(controls.find()).isSameAs(state);
            assertThat(controls.lock()).isSameAs(state);
            controls.latestJournalId(); // Native query must flush the changed domain properties.
            assertThat(
                    db.queryForObject(
                        "select last_error from control_state where id=1", String.class))
                .isEqualTo(expected.lastError);
          });
      var loaded = transactions.execute(_ -> controls.find());
      assertThat(loaded)
          .usingRecursiveComparison()
          .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
          .isEqualTo(expected);
      assertThat(db.queryForObject("select version from control_state where id=1", Long.class))
          .isGreaterThan(before);
    } finally {
      transactions.executeWithoutResult(_ -> copyDomain(original, controls.lock()));
    }
  }

  private static void copyDomain(ControlState from, ControlState to) {
    try {
      for (var field : ControlState.class.getDeclaredFields()) {
        field.setAccessible(true);
        field.set(to, field.get(from));
      }
    } catch (IllegalAccessException e) {
      throw new AssertionError(e);
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void pessimisticLockBlocksCompetingTransactionUntilDomainChangeCommits(boolean instrument)
      throws Exception {
    String id = "lock-" + UUID.randomUUID();
    if (instrument)
      transactions.executeWithoutResult(
          _ -> {
            controls.lock();
            controls.lockInstrument(id);
          });
    try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      var contenderStarted = new java.util.concurrent.CountDownLatch(1);
      var future =
          transactions.execute(
              _ -> {
                if (instrument) controls.lockInstrument(id).reason = id;
                else controls.lock().lastError = id;
                var waiting =
                    executor.submit(
                        () ->
                            transactions.execute(
                                ignored -> {
                                  contenderStarted.countDown();
                                  return instrument
                                      ? controls.lockInstrument(id).reason
                                      : controls.lock().lastError;
                                }));
                try {
                  assertThat(contenderStarted.await(5, java.util.concurrent.TimeUnit.SECONDS))
                      .isTrue();
                  assertThatThrownBy(
                          () -> waiting.get(200, java.util.concurrent.TimeUnit.MILLISECONDS))
                      .isInstanceOf(java.util.concurrent.TimeoutException.class);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  throw new AssertionError(e);
                }
                return waiting;
              });
      assertThat(future.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(id);
    }
  }

  @Test
  void instrumentDomainKeepsIdentityCommitVersionAndRollbackAcrossRepositoryReads() {
    String id = "domain-" + UUID.randomUUID();
    transactions.executeWithoutResult(
        _ -> {
          controls.lock();
          var state = controls.lockInstrument(id);
          state.paused = true;
          state.waiting = true;
          state.reconciled = true;
          state.reason = "initial";
          assertThat(controls.instruments()).anySatisfy(row -> assertThat(row).isSameAs(state));
        });
    long before =
        db.queryForObject(
            "select version from instrument_state where instrument_id=?", Long.class, id);
    transactions.executeWithoutResult(
        _ -> {
          var state = controls.lockInstrument(id);
          assertThat(state.paused && state.waiting && state.reconciled).isTrue();
          assertThat(state.reason).isEqualTo("initial");
          state.reason = "committed";
        });
    assertThat(
            db.queryForObject(
                "select version from instrument_state where instrument_id=?", Long.class, id))
        .isGreaterThan(before);
    transactions.executeWithoutResult(
        status -> {
          controls.lock();
          var state = controls.lockInstrument(id);
          state.reason = "rollback";
          controls.lockInstrument(id + "-rollback");
          controls.latestJournalId();
          assertThat(
                  db.queryForObject(
                      "select reason from instrument_state where instrument_id=?",
                      String.class,
                      id))
              .isEqualTo("rollback");
          status.setRollbackOnly();
        });
    assertThat(
            db.queryForObject(
                "select reason from instrument_state where instrument_id=?", String.class, id))
        .isEqualTo("committed");
    assertThat(
            db.queryForObject(
                "select count(*) from instrument_state where instrument_id=?",
                Integer.class,
                id + "-rollback"))
        .isZero();
  }

  @Test
  void jpaStateJournalAndJdbcOutboxRollbackTogetherEvenAfterFlush() {
    String marker = "rollback-" + UUID.randomUUID();
    String before =
        db.queryForObject("select last_error from control_state where id=1", String.class);
    long version = db.queryForObject("select version from control_state where id=1", Long.class);
    transactions.executeWithoutResult(
        tx -> {
          var state = controls.lock();
          state.lastError = marker;
          controls.appendJournal(clock.instant(), "REPOSITORY_ROLLBACK", null, marker);
          notifications.publish("REPOSITORY_ROLLBACK", null, clock.instant(), marker);
          // Native JPA query keeps the original auto-flush behavior and sees the pending journal
          // write.
          assertThat(controls.latestJournalId()).isPositive();
          assertThat(controls.journalDetailsAfter("REPOSITORY_ROLLBACK", 0)).contains(marker);
          assertThat(
                  db.queryForObject(
                      "select last_error from control_state where id=1", String.class))
              .isEqualTo(marker);
          tx.setRollbackOnly();
        });
    assertThat(db.queryForObject("select last_error from control_state where id=1", String.class))
        .isEqualTo(before);
    assertThat(db.queryForObject("select version from control_state where id=1", Long.class))
        .isEqualTo(version);
    assertThat(
            db.queryForObject(
                "select count(*) from journal_entry where category in ('REPOSITORY_ROLLBACK','NOTIFICATION_REPOSITORY_ROLLBACK')",
                Integer.class))
        .isZero();
    assertThat(
            db.queryForObject(
                "select count(*) from notification where category='REPOSITORY_ROLLBACK'",
                Integer.class))
        .isZero();
  }

  @Test
  void stagedCandidateSurvivesOuterRollbackButQualificationAndPointerDoNot() {
    UUID id = UUID.randomUUID();
    Instant at = clock.instant();
    var source = new CapitalEvidence("source", new BigDecimal("3"), at, at, true, "synthetic");
    var mirror = new CapitalEvidence("mirror", BigDecimal.ONE, at, at, true, "synthetic");
    UUID before =
        db.queryForObject(
            "select active_capital_candidate_id from control_state where id=1", UUID.class);
    var attemptRef = new java.util.concurrent.atomic.AtomicReference<ControlService.Attempt>();
    var receipt =
        transactions.execute(
            tx -> {
              var state = controls.lock();
              long now = System.nanoTime();
              var attempt =
                  new ControlService.Attempt(id, state.generation, "MANUAL", now, now, now, at);
              attemptRef.set(attempt);
              var staged = candidates.stage(attempt, source, mirror);
              assertThat(
                      db.queryForObject(
                          "select status from capital_candidate where id=?", String.class, id))
                  .isEqualTo("UNACCEPTED");
              candidates.qualify(attempt, staged);
              state.activeCapitalCandidateId = id;
              assertThat(candidates.accepted(state)).isEqualTo(staged.values());
              controls.latestJournalId();
              assertThat(
                      db.queryForObject(
                          "select active_capital_candidate_id from control_state where id=1",
                          UUID.class))
                  .isEqualTo(id);
              tx.setRollbackOnly();
              return staged;
            });
    assertThat(
            db.queryForObject("select status from capital_candidate where id=?", String.class, id))
        .isEqualTo("UNACCEPTED");
    assertThat(
            db.queryForObject(
                "select active_capital_candidate_id from control_state where id=1", UUID.class))
        .isEqualTo(before);
    assertThat(candidateRows.accepted(id)).isEmpty();
    transactions.executeWithoutResult(
        tx -> {
          var state = controls.lock();
          candidates.qualify(attemptRef.get(), receipt);
          state.activeCapitalCandidateId = id;
        });
    var accepted = transactions.execute(tx -> candidates.accepted(controls.find()));
    assertThat(accepted).isEqualTo(receipt.values());
    assertThatThrownBy(
            () ->
                transactions.executeWithoutResult(
                    tx -> candidates.qualify(attemptRef.get(), receipt)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(candidateRows.accepted(id)).isPresent();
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
