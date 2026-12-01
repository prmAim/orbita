package ru.orbita.copy;

import static org.assertj.core.api.Assertions.assertThat;
import static ru.orbita.broker.WholeChainBrokerSimulator.CNY_RUB;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ru.orbita.broker.BrokerGateway;
import ru.orbita.broker.BrokerGateway.Side;
import ru.orbita.broker.SourceFeedLifecycle;
import ru.orbita.broker.WholeChainBrokerSimulator;
import ru.orbita.control.AlgorithmVersion;
import ru.orbita.control.ControlService;
import ru.tinkoff.piapi.contract.v1.*;

class CurrencyPairCopyIT {
  @TempDir Path certificates;

  @ParameterizedTest
  @EnumSource(Side.class)
  void repeatsOneSourceLotOfCnyForRubAtUnitCoefficient(Side side) throws Exception {
    try (var postgres = new PostgreSQLContainer("postgres:17.11");
        var bank = WholeChainBrokerSimulator.currencyPair(certificates)) {
      postgres.start();
      var clock = new CopyLifecycleIT.MutableClock();
      try (var app = WholeChainTestApplication.start(postgres, bank, clock)) {
        var control = app.getBean(ControlService.class);
        control.markReconciled();
        assertThat(control.start().mode()).isEqualTo("SHADOW");
        app.getBean(SourceFeedLifecycle.class).ensureObservation();
        assertThat(bank.awaitSubscription(Duration.ofSeconds(5))).isTrue();
        assertThat(bank.awaitMirrorOrderSubscription(Duration.ofSeconds(5))).isTrue();
        await(
            () ->
                Boolean.TRUE.equals(
                    app.getBean(org.springframework.jdbc.core.JdbcTemplate.class)
                        .queryForObject(
                            "select feed_ready from control_state where id=1", Boolean.class)));
        assertThat(app.getBean(ReconciliationService.class).reconcile()).isTrue();
        var algorithm = app.getBean(AlgorithmVersion.class).current();
        control.shadowChecked(algorithm, "BUY", true);
        control.shadowChecked(algorithm, "SELL", true);
        control.confirmLiveAcceptance();
        control.enableAutomatic();
        assertThat(control.status().coefficient()).isEqualByComparingTo("1");

        // A sale needs one previously copied, owned lot. Establish it before measuring the sale.
        if (side == Side.SELL) {
          copyExecution(app, bank, clock, "opening", Side.BUY);
          await(
              () ->
                  app.getBean(CopyService.class).intents().stream()
                      .anyMatch(i -> "FINAL".equals(i.status())));
          assertThat(
                  app.getBean(BrokerGateway.class)
                      .positions(WholeChainBrokerSimulator.MIRROR)
                      .positions())
              .filteredOn(position -> position.instrumentId().equals(CNY_RUB.id()))
              .singleElement()
              .satisfies(
                  position -> {
                    assertThat(position.totalPieces()).isEqualByComparingTo("1");
                    assertThat(position.availabilityQualified()).isFalse();
                    assertThat(position.availablePieces()).isNull();
                  });
        }
        int priorPosts = bank.calls("PostOrder").size();
        copyExecution(app, bank, clock, "measured", side);
        app.getBean(TradingService.class).dispatchReady();
        assertThat(bank.calls("PostOrder").stream().skip(priorPosts))
            .singleElement()
            .satisfies(
                call -> {
                  var post = (PostOrderRequest) call.request();
                  assertThat(post.getAccountId()).isEqualTo(WholeChainBrokerSimulator.MIRROR);
                  assertThat(post.getInstrumentId()).isEqualTo(CNY_RUB.id());
                  assertThat(post.getDirection())
                      .isEqualTo(
                          side == Side.BUY
                              ? OrderDirection.ORDER_DIRECTION_BUY
                              : OrderDirection.ORDER_DIRECTION_SELL);
                  assertThat(post.getQuantity()).isEqualTo(1);
                  assertThat(post.getOrderType()).isEqualTo(OrderType.ORDER_TYPE_LIMIT);
                  assertThat(post.getPriceType()).isEqualTo(PriceType.PRICE_TYPE_CURRENCY);
                  assertThat(post.getConfirmMarginTrade()).isFalse();
                  var limit =
                      BigDecimal.valueOf(post.getPrice().getUnits())
                          .add(BigDecimal.valueOf(post.getPrice().getNano(), 9));
                  assertThat(limit).isEqualByComparingTo(side == Side.BUY ? "12.40" : "12.28");
                });
        assertThat(bank.calls("CancelOrder")).isEmpty();
      }
    }
  }

  private static void copyExecution(
      ConfigurableApplicationContext app,
      WholeChainBrokerSimulator bank,
      CopyLifecycleIT.MutableClock clock,
      String id,
      Side side)
      throws Exception {
    var copies = app.getBean(CopyService.class);
    int before = copies.intents().size();
    clock.now = clock.now.plusSeconds(1);
    bank.emitSource(CNY_RUB.id(), id, id + "-order", side, 1, CNY_RUB.price(), clock.instant());
    await(() -> copies.intents().size() == before + 1);
    app.getBean(TradingService.class).dispatchReady();
  }

  private static void await(BooleanSupplier ready) throws InterruptedException {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (!ready.getAsBoolean() && System.nanoTime() < end) Thread.sleep(10);
    assertThat(ready.getAsBoolean()).isTrue();
  }
}
