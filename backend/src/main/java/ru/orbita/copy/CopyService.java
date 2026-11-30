package ru.orbita.copy;

import static ru.orbita.copy.SourceExecutionRules.*;

import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.broker.BrokerGateway.SourceExecution;
import ru.orbita.broker.SourceFeedJournal;
import ru.orbita.control.ControlService;
import ru.orbita.control.OrbitaProperties;
import ru.orbita.control.TimeAuthority;
import ru.orbita.journal.JournalEntry;
import ru.orbita.notifications.NotificationPublisher;
import ru.orbita.persistence.PostgresTimestampPrecision;

/**
 * Durable execution-input seam: receipt, acceptance and each lot decision are independent facts.
 */
@Service
public class CopyService {
  private final CopyRepository repository;
  private final TransactionTemplate tx;
  private final ControlService control;
  private final Clock clock;
  private final OrbitaProperties properties;
  private final NotificationPublisher notifications;
  private final TimeAuthority time;

  public CopyService(
      CopyRepository repository,
      TransactionTemplate tx,
      ControlService control,
      Clock clock,
      OrbitaProperties properties,
      NotificationPublisher notifications,
      TimeAuthority time) {
    this.repository = repository;
    this.tx = tx;
    this.control = control;
    this.clock = clock;
    this.properties = properties;
    this.notifications = notifications;
    this.time = time;
  }

  public record Decision(
      String executionId, String disposition, BigDecimal acceptedCoefficient, long newLots) {}

  public Decision accept(SourceExecution source) {
    return accept(source, false);
  }

  public Decision acceptRecovered(SourceExecution source) {
    return accept(source, true);
  }

  public boolean acceptRecovered(SourceExecution raw, SourceExecution canonical) {
    return acceptRecovered(raw, canonical, canonical.tradeId());
  }

  public boolean acceptRecovered(
      SourceExecution raw, SourceExecution canonical, String canonicalTradeId) {
    SourceExecutionRules.validate(canonical, properties.sourceAccount());
    if (!aliasPairMatches(raw, canonical) || canonicalTradeId == null || canonicalTradeId.isBlank())
      return false;
    return tx.execute(
        _ -> {
          control.lockForSourceRecovery();
          String fingerprint = aliasFingerprint(raw);
          var rawAlias = findAlias(raw.accountId(), raw.tradeId());
          var stageAlias = findAlias(raw.accountId(), canonicalTradeId);
          if (!aliasMatches(rawAlias, canonicalTradeId, fingerprint)
              || !aliasMatches(stageAlias, canonicalTradeId, fingerprint)) return false;

          var rawEvent = repository.execution(key(raw.accountId(), raw.tradeId()));
          var stageEvent = repository.execution(key(raw.accountId(), canonicalTradeId));
          if (rawAlias == null && stageAlias == null && rawEvent == null && stageEvent == null) {
            if (!canonical.tradeId().equals(canonicalTradeId)
                || !aliasTargetsAgree(raw.accountId(), canonicalTradeId, canonicalTradeId))
              return false;
            accept(canonical, true);
            saveRecoveryAliases(raw, canonicalTradeId, canonicalTradeId, fingerprint);
            return true;
          }
          String targetTradeId =
              rawAlias != null
                  ? rawAlias.executionTradeId
                  : stageAlias != null
                      ? stageAlias.executionTradeId
                      : rawEvent != null
                              && "RECEIVED".equals(rawEvent.disposition)
                              && stageEvent != null
                          ? stageEvent.tradeId
                          : rawEvent != null ? rawEvent.tradeId : stageEvent.tradeId;
          var targetEvent = repository.execution(key(raw.accountId(), targetTradeId));
          if (targetEvent == null
              || !(canonical.tradeId().equals(canonicalTradeId)
                  || (rawAlias != null && canonical.tradeId().equals(targetTradeId)))
              || !aliasEventMatches(targetEvent, canonical)
              || !aliasTargetsAgree(raw.accountId(), canonicalTradeId, targetTradeId)) return false;

          boolean mergeRawEvent = rawEvent != null && rawEvent != targetEvent;
          if (mergeRawEvent
              && (!"RECEIVED".equals(rawEvent.disposition)
                  || rawEvent.acceptedSequence != 0
                  || !aliasEventMatches(rawEvent, canonical))) return false;
          if (stageEvent != null && stageEvent != targetEvent) return false;
          if ("SKIPPED".equals(targetEvent.disposition))
            return !mergeRawEvent
                && ((rawAlias != null && stageAlias != null)
                    || (targetTradeId.equals(raw.tradeId())
                        && targetTradeId.equals(canonicalTradeId)))
                && targetEvent.acceptedSequence == 0
                && targetEvent.executedAt != null
                && same(targetEvent, canonical);
          if (!"ACCEPTED".equals(targetEvent.disposition)
              && !"RECEIVED".equals(targetEvent.disposition)) return false;

          if (mergeRawEvent) {
            mergeReceiptId(
                key(raw.accountId(), rawEvent.tradeId),
                key(targetEvent.accountId, targetEvent.tradeId));
            repository.removeExecutionAndFlush(rawEvent);
          }
          if ("RECEIVED".equals(targetEvent.disposition) && targetEvent.sourceOrderId.isBlank())
            targetEvent.sourceOrderId = canonical.sourceOrderId();
          var acceptedExecution =
              new SourceExecution(
                  canonical.accountId(),
                  targetEvent.tradeId,
                  canonical.sourceOrderId(),
                  canonical.instrumentId(),
                  canonical.side(),
                  canonical.lots(),
                  canonical.price(),
                  canonical.currency(),
                  canonical.executedAt(),
                  targetEvent.receivedAt);
          accept(acceptedExecution, true);
          saveRecoveryAliases(raw, targetTradeId, canonicalTradeId, fingerprint);
          return true;
        });
  }

  private Decision accept(SourceExecution source, boolean recoveryWindowProven) {
    SourceExecutionRules.validate(source, properties.sourceAccount());
    return tx.execute(
        _ -> {
          var gate =
              control
                  .gate(); // single account lock also serializes coefficient acceptance and global
          // resource allocation
          String id = key(source.accountId(), source.tradeId());
          SourceExecutionState event = repository.execution(id);
          if (event != null) {
            event.currency = normalizeCurrency(event.currency);
            if (event.executedAt == null
                && source.executedAt() != null
                && sameExceptTime(event, source)) {
              if ("RECEIVED".equals(event.disposition)) {
                var receipt = repository.receipt(id);
                var current = time.bound();
                if (recoveryWindowProven
                    || (receipt != null
                        && receipt.firstEarliest != null
                        && current.isPresent()
                        && !PostgresTimestampPrecision.normalize(current.get().latest())
                            .isAfter(
                                PostgresTimestampPrecision.normalize(
                                    receipt.firstEarliest.plusSeconds(60))))) {
                  event.executedAt = source.executedAt();
                  calculate(event, gate);
                }
              } else event.executedAt = source.executedAt();
              return decision(event);
            }
            if (!same(event, source)) {
              control.pauseInstrument(
                  source.instrumentId(), "Противоречивые сведения об одном исходном исполнении");
            }
            return decision(event);
          }
          event = new SourceExecutionState();
          event.id = id;
          event.accountId = source.accountId();
          event.tradeId = source.tradeId();
          event.sourceOrderId = source.sourceOrderId();
          event.instrumentId = source.instrumentId();
          event.side = source.side().name();
          event.lots = source.lots();
          event.price = source.price();
          event.currency = normalizeCurrency(source.currency());
          event.executedAt = source.executedAt();
          event.receivedAt = source.receivedAt();
          if (event.executedAt != null) {
            Instant latest = repository.latestExecutionTime(event.instrumentId);
            event.requiresRecovery =
                latest != null
                    && PostgresTimestampPrecision.normalize(event.executedAt)
                        .isBefore(PostgresTimestampPrecision.normalize(latest));
          }
          repository.addSourceExecution(event);
          if (event.requiresRecovery)
            control.instrumentReconciled(
                event.instrumentId,
                true,
                false,
                "Нарушен порядок доставки исходных исполнений; требуется восстановление истории");
          var receipt =
              new JournalEntry(clock.instant(), "SOURCE_RECEIVED", event.instrumentId, id);
          repository.appendJournal(receipt);
          event.receivedSequence = receipt.id();
          calculate(event, gate);
          return decision(event);
        });
  }

  public void retryPending() {
    tx.executeWithoutResult(
        _ -> {
          var gate = control.gate();
          for (var event : repository.pendingExecutions()) calculate(event, gate);
        });
  }

  private void calculate(SourceExecutionState event, ControlService.Gate gate) {
    Instant now = clock.instant();
    if (event.executedAt == null) return;
    Instant executedAt = PostgresTimestampPrecision.normalize(event.executedAt);
    Instant boundary = PostgresTimestampPrecision.normalize(gate.boundary());
    if (boundary == null || !executedAt.isAfter(boundary)) {
      skip(event, "Исполнение до границы наблюдения или возобновления");
      return;
    }
    if (!gate.running()) {
      skip(event, "Исполнение во время ручной остановки");
      return;
    }
    if (gate.exactCoefficient() == null || gate.recalculationPaused() || !gate.reconciled()) return;
    TradePolicy.Age age =
        time.bound()
            .map(
                bound ->
                    TradePolicy.ageRange(
                        executedAt,
                        PostgresTimestampPrecision.normalize(bound.earliest()),
                        PostgresTimestampPrecision.normalize(bound.latest())))
            .orElse(TradePolicy.Age.WAIT_FOR_TIME);
    if (age == TradePolicy.Age.WAIT_FOR_TIME) return;
    if (age != TradePolicy.Age.ALLOWED) {
      skip(
          event,
          age == TradePolicy.Age.EXPIRED
              ? "Возраст исполнения превышает 60 секунд"
              : "Метка исполнения находится в будущем");
      return;
    }
    event.coefficient = gate.coefficient();
    event.ratioNumerator = gate.exactCoefficient().numerator();
    event.ratioDenominator = gate.exactCoefficient().denominator();
    event.contribution = gate.exactCoefficient().multiply(event.lots).decimal(100);
    Rational previous =
        repository.acceptedExecutions(event.sourceOrderId, event.accountId, event.id).stream()
            .map(e -> exactCoefficient(e).multiply(e.lots))
            .reduce(Rational.ZERO, Rational::add);
    event.newLots = CopyCalculation.increment(previous, event.lots, gate.exactCoefficient());
    event.disposition = "ACCEPTED";
    var accepted =
        new JournalEntry(
            now,
            "SOURCE_ACCEPTED",
            event.instrumentId,
            event.id
                + " coefficient="
                + event.ratioNumerator
                + "/"
                + event.ratioDenominator
                + " display="
                + event.coefficient
                + " contribution="
                + event.contribution
                + " increment="
                + event.newLots);
    repository.appendJournal(accepted);
    event.acceptedSequence = accepted.id();
    if (event.newLots == 0) return;
    var intent = new CopyIntent();
    intent.id = UUID.randomUUID();
    intent.executionId = event.id;
    intent.instrumentId = event.instrumentId;
    intent.sourceOrderId = event.sourceOrderId;
    intent.side = event.side;
    intent.currency = event.currency;
    intent.lots = event.newLots;
    intent.referencePrice = event.price;
    intent.executedAt = event.executedAt;
    intent.createdAt = now;
    intent.prioritySequence = event.receivedSequence;
    repository.addCopyIntent(intent);
  }

  private void skip(SourceExecutionState event, String reason) {
    event.disposition = "SKIPPED";
    repository.appendJournal(
        new JournalEntry(
            clock.instant(), "SOURCE_SKIPPED", event.instrumentId, event.id + " " + reason));
    notifications.publish(
        "SOURCE_SKIPPED",
        event.instrumentId,
        clock.instant(),
        TradeNotificationText.sourceSkip(event.instrumentId, event.side, event.lots, reason));
  }

  public List<CopyIntent.View> intents() {
    return tx.execute(_ -> repository.recentIntents().stream().map(CopyIntent::view).toList());
  }

  public List<MirrorPosition.View> positions() {
    return tx.execute(_ -> repository.positions().stream().map(MirrorPosition::view).toList());
  }

  public List<HoldingAllocation.View> holdingAllocations() {
    return tx.execute(
        _ -> repository.holdingAllocations().stream().map(HoldingAllocation::view).toList());
  }

  public List<JournalEntry.View> journal(long beforeId, int limit) {
    return tx.execute(
        _ ->
            repository
                .journal(
                    beforeId <= 0 ? Long.MAX_VALUE : beforeId, Math.max(1, Math.min(200, limit)))
                .stream()
                .map(JournalEntry::view)
                .toList());
  }

  public Optional<String> sourceOrderId(String account, String trade) {
    return tx.execute(
        _ ->
            Optional.ofNullable(repository.execution(key(account, trade)))
                .map(e -> e.sourceOrderId));
  }

  public Optional<SourceExecution> remembered(String account, String trade) {
    return tx.execute(
        _ ->
            Optional.ofNullable(repository.execution(key(account, trade)))
                .map(CopyService::sourceExecution));
  }

  public SourceFeedJournal.AliasLookup sourceExecutionAlias(SourceExecution raw) {
    return tx.execute(
        _ -> {
          var alias = repository.alias(new SourceExecutionAliasId(raw.accountId(), raw.tradeId()));
          if (alias == null)
            return new SourceFeedJournal.AliasLookup(
                SourceFeedJournal.AliasStatus.NONE, null, null);
          boolean missingStreamTime =
              raw.executedAt() == null
                  && raw.sourceOrderId() != null
                  && !raw.sourceOrderId().isBlank();
          if (!missingStreamTime && !alias.fingerprint.equals(aliasFingerprint(raw)))
            return new SourceFeedJournal.AliasLookup(
                SourceFeedJournal.AliasStatus.CONFLICT, null, null);
          var stageAlias = findAlias(raw.accountId(), alias.canonicalTradeId);
          if (stageAlias == null
              || !stageAlias.canonicalTradeId.equals(alias.canonicalTradeId)
              || !stageAlias.executionTradeId.equals(alias.executionTradeId)
              || !stageAlias.fingerprint.equals(alias.fingerprint)
              || !aliasTargetsAgree(
                  raw.accountId(), alias.canonicalTradeId, alias.executionTradeId))
            return new SourceFeedJournal.AliasLookup(
                SourceFeedJournal.AliasStatus.CONFLICT, null, null);
          var canonical = repository.execution(key(raw.accountId(), alias.executionTradeId));
          if (canonical == null
              || canonical.sourceOrderId == null
              || canonical.sourceOrderId.isBlank()
              || !(missingStreamTime
                  ? canonical.executedAt != null && sameExceptTime(canonical, raw)
                  : aliasEventMatches(canonical, raw))
              || !("ACCEPTED".equals(canonical.disposition)
                  || "RECEIVED".equals(canonical.disposition)
                  || ("SKIPPED".equals(canonical.disposition)
                      && canonical.acceptedSequence == 0
                      && canonical.executedAt != null)))
            return new SourceFeedJournal.AliasLookup(
                SourceFeedJournal.AliasStatus.CONFLICT, null, null);
          return new SourceFeedJournal.AliasLookup(
              SourceFeedJournal.AliasStatus.MATCH,
              sourceExecution(canonical),
              alias.canonicalTradeId);
        });
  }

  private SourceExecutionAlias findAlias(String account, String aliasTradeId) {
    return repository.alias(new SourceExecutionAliasId(account, aliasTradeId));
  }

  private boolean aliasMatches(
      SourceExecutionAlias alias, String canonicalTradeId, String fingerprint) {
    return alias == null
        || (alias.canonicalTradeId.equals(canonicalTradeId)
            && alias.fingerprint.equals(fingerprint));
  }

  private boolean aliasTargetsAgree(
      String account, String canonicalTradeId, String executionTradeId) {
    var targets = repository.aliasTargets(account, canonicalTradeId);
    return targets.stream().allMatch(executionTradeId::equals);
  }

  private void saveRecoveryAliases(
      SourceExecution raw, String targetTradeId, String canonicalTradeId, String fingerprint) {
    saveAlias(raw.accountId(), raw.tradeId(), targetTradeId, canonicalTradeId, fingerprint);
    if (!canonicalTradeId.equals(raw.tradeId()))
      saveAlias(raw.accountId(), canonicalTradeId, targetTradeId, canonicalTradeId, fingerprint);
  }

  private void saveAlias(
      String account,
      String aliasTradeId,
      String executionTradeId,
      String canonicalTradeId,
      String fingerprint) {
    if (findAlias(account, aliasTradeId) != null) return;
    repository.addSourceExecutionAlias(
        new SourceExecutionAlias(
            account, aliasTradeId, executionTradeId, canonicalTradeId, fingerprint));
  }

  private void mergeReceiptId(String fromId, String toId) {
    if (fromId.equals(toId)) return;
    var from = repository.receipt(fromId);
    if (from == null) return;
    var to = repository.receipt(toId);
    if (to == null) {
      var replacement = new IncomingReceipt(toId, from.firstReceived);
      replacement.firstEarliest = from.firstEarliest;
      replacement.firstLatest = from.firstLatest;
      repository.removeReceiptAndFlush(from);
      repository.addIncomingReceipt(replacement);
      return;
    }
    if (from.firstReceived.isBefore(to.firstReceived)) {
      to.firstReceived = from.firstReceived;
      to.firstEarliest = from.firstEarliest;
      to.firstLatest = from.firstLatest;
    }
    repository.removeReceipt(from);
  }

  public void skipSource(SourceExecution source, String reason) {
    accept(source);
    tx.executeWithoutResult(
        _ -> {
          control.gate();
          var row = repository.execution(key(source.accountId(), source.tradeId()));
          if ("RECEIVED".equals(row.disposition)) skip(row, reason);
        });
  }

  static String key(String account, String trade) {
    return account.length() + ":" + account + trade;
  }

  static Rational exactCoefficient(SourceExecutionState e) {
    return new Rational(e.ratioNumerator, e.ratioDenominator);
  }

  private static Decision decision(SourceExecutionState event) {
    return new Decision(event.id, event.disposition, event.coefficient, event.newLots);
  }

  private static SourceExecution sourceExecution(SourceExecutionState e) {
    return new SourceExecution(
        e.accountId,
        e.tradeId,
        e.sourceOrderId,
        e.instrumentId,
        ru.orbita.broker.BrokerGateway.Side.valueOf(e.side),
        e.lots,
        e.price,
        e.currency,
        e.executedAt,
        e.receivedAt);
  }
}
