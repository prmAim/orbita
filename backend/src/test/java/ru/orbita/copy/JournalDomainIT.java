package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.journal.JournalEntry;

@SpringBootTest(
    properties = {
      "orbita.source-account=source", "orbita.mirror-account=mirror",
      "orbita.margin-disabled-confirmed=true", "orbita.worker.enabled=false"
    })
@Import(CopyLifecycleIT.Fixture.class)
class JournalDomainIT {
  @Autowired CopyRepository copies;
  @Autowired OrderEvidenceRepository evidence;
  @Autowired TransactionTemplate tx;

  @Test
  void generatedSequenceIdentityAndManagedStateSurviveReload() {
    var value =
        new JournalEntry(
            Instant.parse("2026-11-29T12:00:00Z"),
            "ORDER_EVIDENCE_RECEIVED",
            null,
            UUID.randomUUID().toString());
    tx.executeWithoutResult(
        _ -> {
          copies.appendJournal(value);
          assertThat(value.id()).isPositive(); // SEQUENCE is available before explicit flush.
          assertThat(evidence.pending(value.id() - 1, value.id())).containsExactly(value);
          value.setDetail("updated-" + value.getDetail());
          var rows = copies.journal(value.id() + 1, 1);
          assertThat(rows).containsExactly(value);
          rows.clear(); // Keep the repository's mutable-list contract.
        });
    var loaded = tx.<JournalEntry>execute(_ -> copies.journal(value.id() + 1, 1).getFirst());
    assertThat(loaded).isNotSameAs(value);
    assertThat(loaded.view()).isEqualTo(value.view());
    assertThat(loaded.getInstrument()).isNull();
  }

  @Test
  void flushDoesNotEscapeCallerRollback() {
    var value = new JournalEntry(Instant.now(), "ORDER_EVIDENCE_RECEIVED", "fixture", "{}");
    tx.executeWithoutResult(
        status -> {
          evidence.appendAndFlush(value);
          assertThat(evidence.pending(value.id() - 1, value.id())).containsExactly(value);
          status.setRollbackOnly();
        });
    assertThat(
            tx.<java.util.List<JournalEntry>>execute(
                _ -> evidence.pending(value.id() - 1, value.id())))
        .isEmpty();
  }

  @Test
  void originalNotNullConstraintStillRejectsInvalidEntry() {
    var value = new JournalEntry(Instant.now(), "ORDER_EVIDENCE_RECEIVED", null, null);
    assertThatThrownBy(() -> tx.executeWithoutResult(_ -> evidence.appendAndFlush(value)))
        .isInstanceOf(RuntimeException.class);
  }
}
