package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CopyDomainTest {
  @Test
  void creationUsesExecutionFactsAndRejectsNonPositiveLotsWithoutOrm() {
    var at = Instant.parse("2026-11-29T10:00:00Z");
    var event =
        new CopyIntent.Execution(
            "execution", "instrument", "order", "BUY", "RUB", new BigDecimal("123.125"), at, 42);
    assertThatThrownBy(() -> CopyIntent.fromExecution(event, 0, at))
        .isInstanceOf(IllegalArgumentException.class);
    var intent = CopyIntent.fromExecution(event, 3, at.plusSeconds(1));
    assertThat(intent.id).isNotNull();
    assertThat(intent.executionId).isEqualTo("execution");
    assertThat(intent.prioritySequence).isEqualTo(42);
    assertThat(intent.createdAt).isEqualTo(at.plusSeconds(1));
    assertThat(intent.view().lots()).isEqualTo(3);
    assertThat(intent.view().status()).isEqualTo("WAITING");
  }

  @Test
  void remainingBuyPrincipalUsesOriginalLotSizeAndRetainsFeeReserve() {
    var intent = new CopyIntent();
    intent.side = "BUY";
    intent.requestedLots = 3;
    intent.executedLots = 1;
    intent.limitPrice = new BigDecimal("100");
    intent.commissionReserve = new BigDecimal("5");
    intent.reservedMoney = new BigDecimal("3005");
    intent.reserveRemainingBuyPrincipal();
    assertThat(intent.buyPrincipalPerLot).isEqualByComparingTo("1000");
    assertThat(intent.reservedMoney).isEqualByComparingTo("2005");
    intent.executedLots = 2;
    intent.reserveRemainingBuyPrincipal();
    assertThat(intent.reservedMoney).isEqualByComparingTo("1005");
  }

  @Test
  void unprovenLegacyPrincipalDoesNotReleaseReserve() {
    var intent = new CopyIntent();
    intent.side = "BUY";
    intent.requestedLots = 3;
    intent.executedLots = 1;
    intent.limitPrice = new BigDecimal("100");
    intent.commissionReserve = BigDecimal.ONE;
    intent.reservedMoney = new BigDecimal("902");
    intent.reserveRemainingBuyPrincipal();
    assertThat(intent.buyPrincipalPerLot).isNull();
    assertThat(intent.reservedMoney).isEqualByComparingTo("902");
  }
}
