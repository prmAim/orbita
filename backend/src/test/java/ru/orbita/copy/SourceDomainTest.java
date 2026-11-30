package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceDomainTest {
  private SourceExecutionState event(String id, String side, long lots, long second) {
    var event = new SourceExecutionState();
    event.id = id;
    event.side = side;
    event.lots = BigDecimal.valueOf(lots);
    event.executedAt = Instant.EPOCH.plusSeconds(second);
    return event;
  }

  @Test
  void flatPositionStartsNewCycleWithoutPersistence() {
    var cycles =
        SourceCycles.map(
            List.of(
                event("buy1", "BUY", 3, 1),
                event("sell", "SELL", 3, 2),
                event("buy2", "BUY", 1, 3)));
    assertThat(cycles)
        .containsEntry("buy1", "buy1")
        .containsEntry("sell", "buy1")
        .containsEntry("buy2", "buy2");
  }

  @Test
  void mixedSidesAtSameInstantRemainUnproven() {
    assertThatThrownBy(
            () -> SourceCycles.map(List.of(event("buy", "BUY", 3, 1), event("sell", "SELL", 1, 1))))
        .isInstanceOf(SourceCycles.UnprovenHistory.class);
  }

  @Test
  void saleWithoutProvenHoldingRemainsUnproven() {
    assertThatThrownBy(() -> SourceCycles.map(List.of(event("sell", "SELL", 1, 1))))
        .isInstanceOf(SourceCycles.UnprovenHistory.class);
  }
}
