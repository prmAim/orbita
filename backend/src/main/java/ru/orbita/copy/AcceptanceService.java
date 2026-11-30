package ru.orbita.copy;

import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.broker.BrokerGateway;
import ru.orbita.broker.BrokerGateway.*;
import ru.orbita.control.*;
import ru.orbita.journal.JournalEntry;
import tools.jackson.databind.json.JsonMapper;

/** Automatically replays saved natural executions using retained independent broker evidence. */
@Service
public class AcceptanceService {
  private final AcceptanceRepository repository;
  private final TransactionTemplate tx;
  private final ControlService control;
  private final ObjectProvider<BrokerGateway> gateways;
  private final AlgorithmVersion algorithms;
  private final Clock clock;
  private final OrbitaProperties properties;
  private final ru.orbita.valuation.RubValuation rubValuation;
  private final JsonMapper json;

  public AcceptanceService(
      AcceptanceRepository repository,
      TransactionTemplate tx,
      ControlService control,
      ObjectProvider<BrokerGateway> gateways,
      AlgorithmVersion algorithms,
      Clock clock,
      OrbitaProperties properties,
      ru.orbita.valuation.RubValuation rubValuation,
      JsonMapper json) {
    this.repository = repository;
    this.tx = tx;
    this.control = control;
    this.gateways = gateways;
    this.algorithms = algorithms;
    this.clock = clock;
    this.properties = properties;
    this.rubValuation = rubValuation;
    this.json = json;
  }

  public void verifySavedShadow() {
    BrokerGateway gateway = gateways.getIfAvailable();
    for (String side : List.of("BUY", "SELL")) {
      SourceExecutionState event = tx.execute(_ -> repository.firstAcceptedExecution(side));
      if (event == null) continue;
      boolean exists =
          tx.execute(_ -> repository.successfulChecks(event.id, algorithms.current())) > 0;
      if (exists) {
        control.shadowChecked(algorithms.current(), side, true);
        continue;
      }
      History history = savedHistory(event.id);
      if (history == null) {
        // Legacy protocols retain their text unchanged. A fresh read supplies the structured
        // evidence that later corrected artifacts can replay without another broker request.
        if (gateway == null) continue;
        try {
          history =
              gateway.history(event.executedAt.minusSeconds(1), event.executedAt.plusSeconds(1));
        } catch (RuntimeException e) {
          PersistenceBoundary.rethrowBrokerPersistence(e);
          continue;
        }
      }
      History evidence = history;
      List<SourceExecution> exact =
          history.executions().stream()
              .filter(
                  e -> e.accountId().equals(event.accountId) && e.tradeId().equals(event.tradeId))
              .toList();
      boolean identity =
          history.complete()
              && exact.size() == 1
              && AcceptanceRules.matches(event, exact.getFirst());
      tx.executeWithoutResult(
          _ -> {
            var row = repository.execution(event.id);
            Rational previous = prefix(row);
            Rational ratio = CopyService.exactCoefficient(row);
            long expected = previous.add(ratio.multiply(row.lots)).floor() - previous.floor();
            // Run the installed calculation on the retained source inputs. A former artifact's
            // incorrect output is audit history, not the oracle for a corrected calculation.
            long replayLots = CopyCalculation.increment(previous, row.lots, ratio);
            boolean calculation = replayLots == expected;
            ShadowCheck check = new ShadowCheck();
            check.id = UUID.randomUUID();
            check.executionId = row.id;
            check.algorithmVersion = algorithms.current();
            check.side = side;
            check.checkedAt = clock.instant();
            check.executionMatches = identity;
            check.calculationMatches = calculation;
            check.independentHistory = json.writeValueAsString(evidence);
            check.replayContribution = ratio.multiply(row.lots).decimal(100);
            check.replayNewLots = replayLots;
            check.detail =
                "Независимая история: "
                    + exact
                    + "; исходный коэффициент="
                    + row.coefficient
                    + "; ожидаемый прирост="
                    + expected
                    + "; повторный расчёт="
                    + replayLots
                    + "; исторически сохранённый="
                    + row.newLots;
            repository.addCheck(check);
            control.shadowChecked(algorithms.current(), side, identity && calculation);
            repository.appendJournal(
                new JournalEntry(
                    clock.instant(), "SHADOW_CHECK", row.instrumentId, check.view().toString()));
          });
    }
  }

  private History savedHistory(String executionId) {
    String saved = tx.execute(_ -> repository.savedHistory(executionId));
    return saved == null ? null : json.readValue(saved, History.class);
  }

  public void verifyLive() {
    BrokerGateway gateway = gateways.getIfAvailable();
    if (gateway == null) return;
    var candidates = tx.execute(_ -> repository.liveCandidates());
    for (var intent : candidates) {
      var request =
          new OrderRequest(
              properties.mirrorAccount(),
              intent.id,
              intent.instrumentId,
              Side.valueOf(intent.side),
              intent.requestedLots,
              intent.limitPrice);
      OrderEvidence independent;
      try {
        independent = gateway.reconcile(request);
      } catch (RuntimeException e) {
        PersistenceBoundary.rethrowBrokerPersistence(e);
        continue;
      }
      boolean matches =
          AcceptanceRules.liveMatches(intent, independent, properties.mirrorAccount());
      if (!matches || intent.permittedRubLimit == null) continue;
      Instrument instrument = gateway.instrument(intent.instrumentId);
      BigDecimal executedPrincipal = AcceptanceRules.executedPrincipal(independent, instrument);
      CommissionEvidence fee = gateway.commission(request);
      Instant from =
          independent.fills().stream().map(Fill::executedAt).min(Instant::compareTo).orElse(null);
      Instant through =
          independent.fills().stream().map(Fill::executedAt).max(Instant::compareTo).orElse(null);
      var actual =
          rubValuation.finalCost(
              properties.mirrorAccount(),
              intent.instrumentId,
              intent.currency,
              intent.id,
              executedPrincipal,
              fee,
              from,
              through);
      if (!actual.within(intent.permittedRubLimit)) continue;
      tx.executeWithoutResult(
          _ -> {
            control.confirmLiveAcceptance();
            long recorded = repository.liveAcceptanceRecords(intent.id.toString());
            if (recorded == 0) {
              repository.appendJournal(
                  new JournalEntry(
                      clock.instant(), "LIVE_ACCEPTED", intent.instrumentId, intent.id.toString()));
              repository.appendJournal(
                  new JournalEntry(
                      clock.instant(),
                      "LIVE_COST_VERIFIED",
                      intent.instrumentId,
                      intent.id
                          + " RUB="
                          + actual.rub()
                          + " rate="
                          + actual.reference()
                          + " actualFee="
                          + fee.amount()
                          + " "
                          + fee.currency()));
            }
          });
    }
  }

  public List<ShadowCheck.View> checks() {
    return tx.execute(_ -> repository.recentChecks().stream().map(ShadowCheck::view).toList());
  }

  public record Replay(
      String executionId,
      String accountId,
      String tradeId,
      String sourceOrderId,
      String instrumentId,
      String side,
      BigDecimal sourceLots,
      BigDecimal price,
      String currency,
      Instant executedAt,
      BigDecimal coefficient,
      BigDecimal contribution,
      long newLots,
      String algorithmVersion,
      java.math.BigInteger ratioNumerator,
      java.math.BigInteger ratioDenominator,
      boolean executionMatches,
      boolean calculationMatches,
      String independentEvidence) {}

  /** Read-only server-transfer proof; this never accepts input or creates a trading intent. */
  public Replay replayVerified(String executionId) {
    SourceExecutionState e = tx.execute(_ -> repository.execution(executionId));
    if (e == null || e.coefficient == null || e.executedAt == null)
      throw new IllegalArgumentException("Нет принятого исходного исполнения для теневой проверки");
    BrokerGateway gateway = gateways.getIfAvailable();
    if (gateway == null)
      throw new IllegalStateException("Нет соединения для независимого чтения истории");
    History history = gateway.history(e.executedAt.minusSeconds(1), e.executedAt.plusSeconds(1));
    List<SourceExecution> exact =
        history.executions().stream()
            .filter(row -> e.accountId.equals(row.accountId()) && e.tradeId.equals(row.tradeId()))
            .toList();
    boolean identity =
        history.complete() && exact.size() == 1 && AcceptanceRules.matches(e, exact.getFirst());
    Rational previous = tx.execute(_ -> prefix(e));
    Rational ratio = CopyService.exactCoefficient(e);
    long expected = CopyCalculation.increment(previous, e.lots, ratio);
    boolean calculation =
        e.contribution.compareTo(ratio.multiply(e.lots).decimal(100)) == 0 && e.newLots == expected;
    return new Replay(
        e.id,
        e.accountId,
        e.tradeId,
        e.sourceOrderId,
        e.instrumentId,
        e.side,
        e.lots,
        e.price,
        e.currency,
        e.executedAt,
        e.coefficient,
        e.contribution,
        e.newLots,
        algorithms.current(),
        e.ratioNumerator,
        e.ratioDenominator,
        identity,
        calculation,
        exact.toString());
  }

  private Rational prefix(SourceExecutionState e) {
    return prefixRows(e).stream()
        .map(row -> CopyService.exactCoefficient(row).multiply(row.lots))
        .reduce(Rational.ZERO, Rational::add);
  }

  private List<SourceExecutionState> prefixRows(SourceExecutionState e) {
    return repository.acceptedPrefix(e.accountId, e.sourceOrderId, e.acceptedSequence);
  }
}
