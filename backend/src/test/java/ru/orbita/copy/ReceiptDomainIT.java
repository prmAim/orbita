package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "orbita.source-account=source", "orbita.mirror-account=mirror",
      "orbita.margin-disabled-confirmed=true", "orbita.worker.enabled=false"
    })
@Import(CopyLifecycleIT.Fixture.class)
class ReceiptDomainIT {
  @Autowired CopyRepository copies;
  @Autowired SourceFeedRepository feed;
  @Autowired ManualReconciliationRepository manual;
  @Autowired PositionRecoveryRepository recovery;
  @Autowired TransactionTemplate tx;
  @Autowired EntityManager em;

  private IncomingReceipt incoming() {
    var value =
        new IncomingReceipt(
            UUID.randomUUID().toString(), Instant.parse("2026-11-29T12:34:56.123456Z"));
    value.firstEarliest = value.firstReceived.minusMillis(1);
    value.firstLatest = value.firstReceived.plusMillis(1);
    return value;
  }

  private MirrorTradeReceipt mirror() {
    var value = new MirrorTradeReceipt();
    value.id = UUID.randomUUID().toString();
    value.instrumentId = "receipt-" + value.id;
    value.side = "SELL";
    value.lots = 7;
    value.executedAt = Instant.parse("2026-11-29T12:34:56.123456Z");
    value.manualLotsApplied = -2;
    value.copiedLotsApplied = -5;
    value.sourceCycleId = "cycle-" + value.id;
    return value;
  }

  @Test
  void roundTripIdentityAndPostPersistChangesIncludingNulls() {
    var incoming = incoming();
    var mirror = mirror();
    tx.executeWithoutResult(
        _ -> {
          feed.addReceipt(incoming);
          manual.addReceipt(mirror);
          incoming.firstLatest = incoming.firstLatest.plusMillis(2);
          mirror.copiedLotsApplied = -4;
          assertThat(copies.receipt(incoming.id)).isSameAs(incoming);
          assertThat(feed.receipt(incoming.id)).isSameAs(incoming);
          assertThat(manual.receipt(mirror.id)).isSameAs(mirror);
          assertThat(recovery.appliedManualLots(mirror.sourceCycleId)).isEqualTo(-4);
          var receipts = manual.copiedHoldingReceipts(mirror.instrumentId);
          assertThat(receipts).containsExactly(mirror);
          receipts.clear(); // Adapter retains the mutable-list contract.
        });
    assertThat(tx.<IncomingReceipt>execute(_ -> copies.receipt(incoming.id)))
        .usingRecursiveComparison()
        .isEqualTo(incoming);
    assertThat(tx.<MirrorTradeReceipt>execute(_ -> manual.receipt(mirror.id)))
        .usingRecursiveComparison()
        .isEqualTo(mirror);
    tx.executeWithoutResult(
        _ -> {
          var loaded = feed.receipt(incoming.id);
          loaded.firstEarliest = null;
          loaded.firstLatest = null;
          manual.receipt(mirror.id).sourceCycleId = null;
          assertThat(recovery.unattributedManualReductions(mirror.instrumentId)).isEqualTo(1);
        });
    var loaded = tx.<IncomingReceipt>execute(_ -> copies.receipt(incoming.id));
    assertThat(loaded.firstEarliest).isNull();
    assertThat(loaded.firstLatest).isNull();
    assertThat(tx.<MirrorTradeReceipt>execute(_ -> manual.receipt(mirror.id)).sourceCycleId)
        .isNull();
    assertThat(tx.<IncomingReceipt>execute(_ -> feed.receipt("missing-" + incoming.id))).isNull();
    assertThat(tx.<MirrorTradeReceipt>execute(_ -> manual.receipt("missing-" + mirror.id)))
        .isNull();
  }

  @Test
  void bothReceiptsAndNewRowsRollBackTogetherAfterFlush() {
    var incoming = incoming();
    var mirror = mirror();
    var addedIncoming = incoming();
    var addedMirror = mirror();
    tx.executeWithoutResult(
        _ -> {
          copies.addIncomingReceipt(incoming);
          manual.addReceipt(mirror);
        });
    tx.executeWithoutResult(
        status -> {
          copies.receipt(incoming.id).firstReceived = incoming.firstReceived.plusSeconds(5);
          manual.receipt(mirror.id).manualLotsApplied = -7;
          feed.addReceipt(addedIncoming);
          manual.addReceipt(addedMirror);
          em.flush();
          status.setRollbackOnly();
        });
    assertThat(tx.<IncomingReceipt>execute(_ -> feed.receipt(incoming.id)))
        .usingRecursiveComparison()
        .isEqualTo(incoming);
    assertThat(tx.<MirrorTradeReceipt>execute(_ -> manual.receipt(mirror.id)))
        .usingRecursiveComparison()
        .isEqualTo(mirror);
    assertThat(tx.<IncomingReceipt>execute(_ -> copies.receipt(addedIncoming.id))).isNull();
    assertThat(tx.<MirrorTradeReceipt>execute(_ -> manual.receipt(addedMirror.id))).isNull();
  }

  @Test
  void deleteFlushAndReplacementPreserveRollbackAndCommitOrdering() {
    var original = incoming();
    var replacement = new IncomingReceipt(original.id, original.firstReceived.plusSeconds(1));
    tx.executeWithoutResult(_ -> feed.addReceipt(original));
    tx.executeWithoutResult(
        status -> {
          copies.removeReceiptAndFlush(copies.receipt(original.id));
          copies.addIncomingReceipt(replacement);
          em.flush();
          assertThat(feed.receipt(original.id)).isSameAs(replacement);
          status.setRollbackOnly();
        });
    assertThat(tx.<IncomingReceipt>execute(_ -> feed.receipt(original.id)))
        .usingRecursiveComparison()
        .isEqualTo(original);
    tx.executeWithoutResult(
        _ -> {
          copies.removeReceiptAndFlush(feed.receipt(original.id));
          copies.addIncomingReceipt(replacement);
        });
    assertThat(tx.<IncomingReceipt>execute(_ -> feed.receipt(original.id)))
        .usingRecursiveComparison()
        .isEqualTo(replacement);
  }

  @Test
  void removeWithoutExplicitFlushParticipatesInCallerTransaction() {
    var original = incoming();
    tx.executeWithoutResult(_ -> copies.addIncomingReceipt(original));
    tx.executeWithoutResult(
        status -> {
          copies.removeReceipt(feed.receipt(original.id));
          em.flush();
          status.setRollbackOnly();
        });
    assertThat(tx.<IncomingReceipt>execute(_ -> copies.receipt(original.id))).isNotNull();
    tx.executeWithoutResult(_ -> copies.removeReceipt(feed.receipt(original.id)));
    assertThat(tx.<IncomingReceipt>execute(_ -> copies.receipt(original.id))).isNull();
  }
}
