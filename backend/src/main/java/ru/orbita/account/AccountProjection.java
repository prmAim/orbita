package ru.orbita.account;

import static ru.orbita.account.AccountReadService.*;

import java.math.*;
import java.time.*;
import java.util.*;
import ru.orbita.account.AccountLedgerRepository.*;
import ru.orbita.broker.*;

/** Materializes explicit read evidence; never creates a trading fact or inferred allocation. */
final class AccountProjection {
  private final AccountReadRepository store;
  private final AccountLedgerRepository ledger;
  private final AccountDocumentCodec codec;
  private final String account;
  private final Clock clock;
  private final Map<String, Map<String, Object>> securities = new HashMap<>();
  private final Map<String, InstrumentState> states = new HashMap<>();
  private final Map<String, Position> positions = new HashMap<>();
  private final Map<String, SourceExecution> sources = new LinkedHashMap<>();
  private final Map<String, Map<String, Object>> orders = new LinkedHashMap<>(),
      fills = new LinkedHashMap<>();
  private final Map<String, Intent> intents = new LinkedHashMap<>();
  private final List<Receipt> receipts;

  private record SkipEvidence(String reason, String journalId) {}

  private final Map<String, SkipEvidence> skipEvidence = new HashMap<>();
  private final Set<String> ambiguousSkips = new HashSet<>();
  private final Map<String, AccountReadRepository.Document> rawSecurities = new HashMap<>();
  private final Map<String, List<Fill>> durableFills = new HashMap<>();

  AccountProjection(
      AccountReadRepository store,
      AccountLedgerRepository ledger,
      AccountDocumentCodec codec,
      String account,
      Clock clock) {
    this.store = store;
    this.ledger = ledger;
    this.codec = codec;
    this.account = account;
    this.clock = clock;
    receipts = ledger.receipts();
    for (var fill : ledger.fills())
      durableFills.computeIfAbsent(fill.intentId(), _ -> new ArrayList<>()).add(fill);
  }

  void rebuild() {
    for (var d : store.documents(account, "SECURITY")) {
      securities.put(d.id(), d.data());
      rawSecurities.put(d.id(), d);
    }
    for (var row : ledger.states()) states.put(row.instrumentId(), row);
    for (var row : ledger.positions()) positions.put(row.instrumentId(), row);
    for (var row : ledger.sources()) sources.put(row.id(), row);
    for (var row : ledger.intents()) intents.put(row.id(), row);
    loadSkipEvidence();
    var bankOrders = store.documents(account, "BANK_ORDER");
    var consumed = new HashSet<String>();
    for (var intent : intents.values()) {
      var matching =
          bankOrders.stream()
              .filter(
                  d ->
                      text(d.data(), "requestId").equals(Objects.toString(intent.id(), ""))
                          || !Objects.toString(intent.brokerOrderId(), "").isBlank()
                              && d.id().equals(Objects.toString(intent.brokerOrderId(), "")))
              .toList();
      var bank = matching.size() == 1 ? matching.getFirst() : null;
      if (bank != null) consumed.add(bank.id());
      makeOrder(bank, intent, matching.size() > 1);
    }
    for (var bank : bankOrders) if (!consumed.contains(bank.id())) makeOrder(bank, null, false);
    for (String kind : List.of("ORDER", "ASSET", "OPERATION", "FILL")) store.hide(account, kind);
    for (var order : orders.values())
      store.save(
          account,
          "ORDER",
          text(order, "id"),
          order,
          instant(order.get("updatedAt")),
          active(order));
    for (var fill : fills.values())
      store.save(account, "FILL", text(fill, "id"), fill, clock.instant(), true);
    operations();
    assets();
  }

  private void makeOrder(AccountReadRepository.Document bank, Intent intent, boolean ambiguous) {
    var raw = bank == null ? null : codec.convert(bank.data(), AccountRead.Order.class);
    String id =
        intent == null
            ? encoded("order", bank.id())
            : "intent:" + Objects.toString(intent.id(), "");
    String instrument =
        raw == null ? Objects.toString(intent.instrumentId(), "") : raw.instrumentId();
    String side = raw == null ? Objects.toString(intent.side(), "") : raw.side().name();
    String brokerId = raw == null ? intent.brokerOrderId() : raw.brokerOrderId();
    long requested = raw == null ? number(intent.requestedLots()).longValue() : raw.lotsRequested();
    if (raw == null && requested == 0) requested = number(intent.lots()).longValue();
    long executed = raw == null ? number(intent.executedLots()).longValue() : raw.lotsExecuted();
    if (intent != null) executed = Math.max(executed, number(intent.executedLots()).longValue());
    String status = raw == null ? Objects.toString(intent.status(), "") : raw.status().name();
    boolean cancellation = intent != null && Boolean.TRUE.equals(intent.cancellationPending());
    if (intent != null
        && Set.of("SEND_STARTED", "UNKNOWN", "CANCEL_STARTED")
            .contains(Objects.toString(intent.status(), "")))
      status = Objects.toString(intent.status(), "");
    if (cancellation) status = "CANCEL_STARTED";
    if (intent != null
        && Set.of("FINAL", "RETRIED", "SHADOW", "HALTED")
            .contains(Objects.toString(intent.status(), "")))
      status = Objects.toString(intent.status(), "");
    var rowFills = new ArrayList<Map<String, Object>>();
    if (raw != null) for (var fill : raw.fills()) rowFills.add(fillView(id, fill));
    if (intent != null)
      for (var fill : durableFills.getOrDefault(Objects.toString(intent.id(), ""), List.of())) {
        var price =
            new AccountRead.Price(
                number(fill.price()),
                Objects.toString(fill.currency(), ""),
                "currency per instrument unit");
        var execution =
            new AccountRead.Execution(
                Objects.toString(fill.tradeId(), ""),
                brokerId,
                instrument,
                BrokerGateway.Side.valueOf(side),
                number(fill.lots()),
                "lots",
                price,
                instant(fill.executedAt()),
                null,
                "Durable broker_fill attached to registered intent");
        var old =
            rowFills.stream()
                .filter(f -> text(f, "tradeId").equals(execution.tradeId()))
                .findFirst()
                .orElse(null);
        if (old == null) rowFills.add(fillView(id, execution));
        else if (!samePersistedExecution(old, execution)) ambiguous = true;
      }
    for (var fill : rowFills) fills.put(text(fill, "id"), fill);
    boolean complete =
        !ambiguous
            && (raw == null
                ? rowFills.stream()
                            .map(f -> number(f, "lots"))
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .compareTo(BigDecimal.valueOf(executed))
                        == 0
                    && !Set.of("UNKNOWN", "SEND_STARTED", "CANCEL_STARTED").contains(status)
                : raw.fillsComplete()
                    || intent != null && Objects.toString(intent.status(), "").equals("FINAL"))
            && rowFills.stream()
                    .map(f -> number(f, "lots"))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .compareTo(BigDecimal.valueOf(executed))
                == 0;
    String origin = intent != null ? "ORBITA" : manual(rowFills) ? "MANUAL" : "UNKNOWN";
    String source = intent == null ? null : Objects.toString(intent.executionId(), "");
    var security = securities.getOrDefault(instrument, Map.of());
    var limit =
        raw == null
            ? (intent.limitPrice() == null
                ? null
                : price(
                    number(intent.limitPrice()),
                    Objects.toString(intent.currency(), ""),
                    "currency per instrument unit",
                    "CONFIRMED",
                    null))
            : raw.limitPrice() == null
                ? null
                : price(
                    raw.limitPrice().value(),
                    raw.limitPrice().currency(),
                    raw.limitPrice().unit(),
                    "CONFIRMED",
                    null);
    var created =
        raw == null
            ? instant(intent.sentAt() != null ? intent.sentAt() : intent.createdAt())
            : raw.createdAt();
    var row =
        fields(
            "id",
            id,
            "brokerOrderId",
            brokerId,
            "requestId",
            raw == null ? Objects.toString(intent.id(), "") : raw.requestId(),
            "instrumentId",
            instrument,
            "ticker",
            raw != null && !raw.ticker().isBlank() ? raw.ticker() : text(security, "ticker"),
            "name",
            text(security, "name"),
            "side",
            side,
            "lots",
            Long.toString(requested),
            "executedLots",
            Long.toString(executed),
            "remainingLots",
            Long.toString(Math.max(0, requested - executed)),
            "type",
            raw == null ? "LIMIT" : raw.orderType(),
            "createdAt",
            created,
            "timeSemantics",
            raw == null
                ? intent.sentAt() != null
                    ? "Local submission attempt time"
                    : "Local intent creation time; broker creation unconfirmed"
                : "Broker order creation time",
            "limitPrice",
            limit,
            "status",
            status,
            "origin",
            origin,
            "cancellationPending",
            cancellation,
            "sourceExecutionIds",
            source == null ? List.of() : List.of(source),
            "fills",
            rowFills,
            "executionPrice",
            average(rowFills, BigDecimal.valueOf(executed), complete),
            "updatedAt",
            bank == null ? clock.instant() : bank.observedAt(),
            "complete",
            complete,
            "reason",
            ambiguous
                ? "Several broker orders match one intent"
                : intent != null
                    ? intent.reason()
                    : raw == null ? null : String.join("; ", raw.limitations()));
    orders.put(id, row);
  }

  private boolean manual(List<Map<String, Object>> rowFills) {
    if (rowFills.isEmpty()) return false;
    for (var fill : rowFills) {
      String key = account.length() + ":" + account + text(fill, "tradeId");
      boolean known =
          receipts.stream()
              .anyMatch(
                  r ->
                      Objects.toString(r.id(), "").equals(key)
                          && Objects.toString(r.instrumentId(), "")
                              .equals(text(fill, "instrumentId"))
                          && Objects.toString(r.side(), "").equals(text(fill, "side"))
                          && number(r.lots()).compareTo(number(fill, "lots")) == 0
                          && sameStoredTime(r.executedAt(), fill.get("executedAt")));
      if (!known) return false;
    }
    return true;
  }

  private Map<String, Object> fillView(String orderId, AccountRead.Execution f) {
    return fields(
        "id",
        encoded("fill", orderId, f.tradeId()),
        "orderId",
        orderId,
        "tradeId",
        f.tradeId(),
        "instrumentId",
        f.instrumentId(),
        "side",
        f.side() == null ? null : f.side().name(),
        "lots",
        str(f.quantity()),
        "price",
        f.price() == null
            ? price(null, null, null, "UNCONFIRMED", "Execution price unavailable")
            : price(f.price().value(), f.price().currency(), f.price().unit(), "CONFIRMED", null),
        "executedAt",
        f.executedAt(),
        "commission",
        f.commission() == null
            ? null
            : price(
                f.commission().value(),
                f.commission().currency(),
                f.commission().unit(),
                "CONFIRMED",
                null),
        "provenance",
        f.source(),
        "complete",
        f.quantity() != null && f.price() != null && f.executedAt() != null);
  }

  private void loadSkipEvidence() {
    for (var event : ledger.skippedExecutions()) {
      String detail = Objects.toString(event.detail(), "");
      var candidates =
          sources.values().stream()
              .filter(
                  s ->
                      Objects.toString(s.instrumentId(), "")
                              .equals(Objects.toString(event.instrument(), ""))
                          && detail.startsWith(Objects.toString(s.id(), "") + " "))
              .map(s -> Objects.toString(s.id(), ""))
              .toList();
      if (candidates.size() == 1) {
        String id = candidates.getFirst();
        skipEvidence.put(
            id,
            new SkipEvidence(detail.substring(id.length() + 1), Objects.toString(event.id(), "")));
      } else if (candidates.size() > 1) ambiguousSkips.addAll(candidates);
    }
  }

  private String sourceSkipReason(String sourceId) {
    var exact = skipEvidence.get(sourceId);
    return exact != null
        ? exact.reason()
        : ambiguousSkips.contains(sourceId)
            ? "Причина пропуска не подтверждена: неоднозначная связь с журналом"
            : null;
  }

  private void operations() {
    for (var source : sources.values()) {
      String sourceId = Objects.toString(source.id(), "");
      var related =
          orders.values().stream()
              .filter(o -> ((List<?>) o.get("sourceExecutionIds")).contains(sourceId))
              .toList();
      var unique = new LinkedHashMap<String, Map<String, Object>>();
      for (var order : related)
        for (var fill : rowFills(order)) unique.putIfAbsent(text(fill, "id"), fill);
      var groupFills = new ArrayList<>(unique.values());
      BigDecimal executed =
          related.stream()
              .map(o -> number(o, "executedLots"))
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      var intentRows =
          intents.values().stream()
              .filter(i -> Objects.toString(i.executionId(), "").equals(sourceId))
              .toList();
      BigDecimal target =
          intentRows.stream()
              .filter(i -> i.retryOf() == null)
              .map(i -> number(i.lots()))
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      BigDecimal skipped =
          intentRows.stream()
              .map(i -> number(i.skippedLots()))
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      String instrument = Objects.toString(source.instrumentId(), "");
      var security = securities.getOrDefault(instrument, Map.of());
      boolean complete = related.stream().allMatch(o -> Boolean.TRUE.equals(o.get("complete")));
      var row =
          fields(
              "id",
              encoded("source", sourceId),
              "sourceExecutionId",
              sourceId,
              "instrumentId",
              instrument,
              "ticker",
              text(security, "ticker"),
              "name",
              text(security, "name"),
              "side",
              Objects.toString(source.side(), ""),
              "time",
              instant(source.executedAt()),
              "timeSemantics",
              "Source execution time",
              "sourceLots",
              str(source.lots()),
              "coefficient",
              str(source.coefficient()),
              "targetLots",
              str(target),
              "executedLots",
              str(executed),
              "skippedLots",
              str(skipped),
              "result",
              related.isEmpty()
                  ? Objects.toString(source.disposition(), "")
                  : related.stream().map(o -> text(o, "status")).distinct().count() == 1
                      ? text(related.getFirst(), "status")
                      : "MIXED",
              "reason",
              related.stream()
                  .map(o -> nullable(o, "reason"))
                  .filter(Objects::nonNull)
                  .findFirst()
                  .orElse(sourceSkipReason(sourceId)),
              "journalId",
              skipEvidence.containsKey(sourceId) ? skipEvidence.get(sourceId).journalId() : null,
              "origin",
              "ORBITA",
              "orderIds",
              related.stream().map(o -> text(o, "id")).toList(),
              "fills",
              groupFills,
              "lastExecutionAt",
              latest(groupFills),
              "executionPrice",
              average(groupFills, executed, complete),
              "complete",
              complete
                  && (!ambiguousSkips.contains(sourceId) || skipEvidence.containsKey(sourceId)));
      store.save(account, "OPERATION", text(row, "id"), row, clock.instant(), true);
    }
    for (var order : orders.values())
      if (((List<?>) order.get("sourceExecutionIds")).isEmpty()) {
        var row =
            fields(
                "id",
                text(order, "id"),
                "sourceExecutionId",
                null,
                "instrumentId",
                order.get("instrumentId"),
                "ticker",
                order.get("ticker"),
                "name",
                order.get("name"),
                "side",
                order.get("side"),
                "time",
                order.get("createdAt"),
                "timeSemantics",
                order.get("timeSemantics"),
                "sourceLots",
                null,
                "coefficient",
                null,
                "targetLots",
                null,
                "executedLots",
                order.get("executedLots"),
                "skippedLots",
                null,
                "result",
                order.get("status"),
                "journalId",
                null,
                "reason",
                "Нет исходного исполнения автоследования",
                "origin",
                order.get("origin"),
                "orderIds",
                List.of(order.get("id")),
                "fills",
                order.get("fills"),
                "lastExecutionAt",
                latest(rowFills(order)),
                "executionPrice",
                order.get("executionPrice"),
                "complete",
                order.get("complete"));
        store.save(
            account, "OPERATION", text(row, "id"), row, instant(order.get("updatedAt")), true);
      }
    for (var d : store.documents(account, "BANK_FILL")) {
      var execution = codec.convert(d.data(), AccountRead.Execution.class);
      if (fills.values().stream().anyMatch(f -> sameExecution(f, execution))) continue;
      var view = fillView(nullSafeOrder(execution), execution);
      view.put("orderId", null);
      fills.put(text(view, "id"), view);
      store.save(account, "FILL", text(view, "id"), view, d.observedAt(), true);
      var security = securities.getOrDefault(execution.instrumentId(), Map.of());
      var row =
          fields(
              "id",
              d.id(),
              "sourceExecutionId",
              null,
              "instrumentId",
              execution.instrumentId(),
              "ticker",
              text(security, "ticker"),
              "name",
              text(security, "name"),
              "side",
              execution.side() == null ? null : execution.side().name(),
              "time",
              execution.executedAt(),
              "timeSemantics",
              "Unlinked broker execution time",
              "sourceLots",
              null,
              "coefficient",
              null,
              "targetLots",
              null,
              "executedLots",
              null,
              "skippedLots",
              null,
              "result",
              "UNLINKED_EVIDENCE",
              "journalId",
              null,
              "reason",
              "Execution observed; order linkage and cross-service deduplication unconfirmed; excluded from grouped totals",
              "origin",
              manual(List.of(view)) ? "MANUAL" : "UNKNOWN",
              "orderIds",
              List.of(),
              "fills",
              List.of(view),
              "lastExecutionAt",
              execution.executedAt(),
              "executionPrice",
              price(null, null, null, "UNCONFIRMED", "Order completeness/link unavailable"),
              "complete",
              false);
      store.save(account, "OPERATION", d.id(), row, d.observedAt(), true);
    }
  }

  private static String nullSafeOrder(AccountRead.Execution e) {
    return e.brokerOrderId() == null ? encoded("unlinked", e.tradeId()) : e.brokerOrderId();
  }

  /** Normalize only a known PostgreSQL timestamptz boundary, never two raw broker observations. */
  private static boolean sameStoredTime(Object storedValue, Object rawValue) {
    Instant stored = instant(storedValue), raw = instant(rawValue);
    if (stored == null || raw == null) return false;
    long micros = (raw.getNano() + 500L) / 1000L;
    return stored.equals(Instant.ofEpochSecond(raw.getEpochSecond(), micros * 1000L));
  }

  private static boolean samePersistedExecution(
      Map<String, Object> raw, AccountRead.Execution stored) {
    if (!sameStoredTime(stored.executedAt(), raw.get("executedAt"))) return false;
    var atStoredPrecision = new LinkedHashMap<String, Object>(raw);
    atStoredPrecision.put("executedAt", stored.executedAt());
    return sameExecution(atStoredPrecision, stored);
  }

  private static boolean sameExecution(Map<String, Object> f, AccountRead.Execution e) {
    var p = (Map<?, ?>) f.get("price");
    return text(f, "tradeId").equals(e.tradeId())
        && text(f, "instrumentId").equals(e.instrumentId())
        && Objects.equals(f.get("side"), e.side() == null ? null : e.side().name())
        && number(f, "lots").compareTo(e.quantity()) == 0
        && e.price() != null
        && Objects.equals(p.get("currency"), e.price().currency())
        && new BigDecimal(p.get("value").toString()).compareTo(e.price().value()) == 0
        && Objects.equals(instant(f.get("executedAt")), e.executedAt());
  }

  private void assets() {
    var freshness = store.freshness(account, clock.instant());
    var executionScope = (Map<?, ?>) freshness.getOrDefault("executions", Map.of());
    boolean scopeComplete = Boolean.TRUE.equals(executionScope.get("complete"));
    for (var d : rawSecurities.values()) {
      if (!d.current()) continue;
      var security = codec.convert(d.data(), AccountRead.Security.class);
      String instrument = security.instrumentId();
      var state =
          states.getOrDefault(instrument, new InstrumentState(instrument, null, false, false));
      String reason = state.reason();
      var position = positions.get(instrument);
      boolean composition =
          position != null
              && Boolean.TRUE.equals(position.brokerInventoryQualified())
              && security.totalLots() != null
              && number(position.copiedLots())
                      .add(number(position.manualLots()))
                      .compareTo(security.totalLots())
                  == 0;
      var candidates =
          fills.values().stream()
              .filter(
                  f -> text(f, "instrumentId").equals(instrument) && f.get("executedAt") != null)
              .toList();
      var latest = latest(candidates);
      var atLatest =
          latest == null
              ? List.<Map<String, Object>>of()
              : candidates.stream()
                  .filter(f -> latest.equals(instant(f.get("executedAt"))))
                  .toList();
      var lastOrders = atLatest.stream().map(f -> nullable(f, "orderId")).distinct().toList();
      String lastOrder = lastOrders.size() == 1 ? lastOrders.getFirst() : null;
      var order = lastOrder == null ? null : orders.get(lastOrder);
      boolean historyComplete =
          scopeComplete
              && latest != null
              && executionScope.get("from") != null
              && executionScope.get("through") != null
              && !latest.isBefore(instant(executionScope.get("from")))
              && !latest.isAfter(instant(executionScope.get("through")));
      Object executionPrice =
          historyComplete && order != null
              ? order.get("executionPrice")
              : price(
                  null,
                  null,
                  null,
                  historyComplete && latest == null ? "NO_EXECUTIONS" : "UNCONFIRMED",
                  latest == null
                      ? "History does not establish absence of executions"
                      : "Latest execution/order or history completeness unconfirmed");
      String journalId =
          reason == null ? null : ledger.latestJournalId(instrument, reason).orElse(null);
      var row =
          fields(
              "id",
              instrument,
              "instrumentId",
              instrument,
              "ticker",
              security.ticker(),
              "name",
              security.name(),
              "state",
              Boolean.TRUE.equals(state.paused())
                  ? "PAUSED"
                  : Boolean.TRUE.equals(state.waiting()) ? "WAITING" : "READY",
              "reason",
              reason,
              "journalId",
              journalId,
              "copiedLots",
              composition ? str(position.copiedLots()) : null,
              "manualLots",
              composition ? str(position.manualLots()) : null,
              "brokerLots",
              str(security.totalLots()),
              "lastExecutionAt",
              latest,
              "lastExecutionId",
              atLatest.size() == 1 ? atLatest.getFirst().get("id") : null,
              "lastOrderId",
              lastOrder,
              "executionPrice",
              executionPrice,
              "updatedAt",
              d.observedAt(),
              "complete",
              security.totalLots() != null && historyComplete);
      store.save(account, "ASSET", instrument, row, d.observedAt(), true);
    }
  }

  private static boolean active(Map<String, Object> row) {
    return !Set.of(
            "FILLED",
            "CANCELLED",
            "REJECTED",
            "DONE",
            "SKIPPED",
            "DISCARDED",
            "FINAL",
            "WAITING",
            "RETRIED",
            "SHADOW",
            "HALTED")
        .contains(text(row, "status"));
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> rowFills(Map<String, Object> order) {
    return (List<Map<String, Object>>) order.get("fills");
  }

  private static Instant latest(Collection<Map<String, Object>> rows) {
    return rows.stream()
        .map(r -> instant(r.get("executedAt")))
        .filter(Objects::nonNull)
        .max(Comparator.naturalOrder())
        .orElse(null);
  }

  private static Map<String, Object> average(
      List<Map<String, Object>> rows, BigDecimal expected, boolean complete) {
    if (!complete)
      return price(null, null, null, "UNCONFIRMED", "Executed portion incomplete or ambiguous");
    if (expected.signum() == 0 && rows.isEmpty())
      return price(null, null, null, "NO_EXECUTIONS", null);
    BigDecimal qty = BigDecimal.ZERO, numerator = BigDecimal.ZERO;
    String currency = null, unit = null;
    var seen = new HashSet<String>();
    for (var fill : rows) {
      if (!seen.add(text(fill, "id"))) continue;
      var p = (Map<?, ?>) fill.get("price");
      if (!Boolean.TRUE.equals(fill.get("complete")) || p == null || p.get("value") == null)
        return price(null, null, null, "UNCONFIRMED", "Missing actual execution evidence");
      String c = Objects.toString(p.get("currency"), "");
      String u = Objects.toString(p.get("unit"), "");
      if (currency != null && (!currency.equals(c) || !unit.equals(u)))
        return price(null, null, null, "UNCONFIRMED", "Mixed execution currency/unit");
      currency = c;
      unit = u;
      var lots = number(fill, "lots");
      qty = qty.add(lots);
      numerator = numerator.add(lots.multiply(new BigDecimal(p.get("value").toString())));
    }
    if (qty.signum() <= 0 || qty.compareTo(expected) != 0)
      return price(null, currency, unit, "UNCONFIRMED", "Quantity completeness unconfirmed");
    return price(numerator.divide(qty, MathContext.DECIMAL128), currency, unit, "CONFIRMED", null);
  }

  private static Map<String, Object> price(
      BigDecimal value, String currency, String unit, String status, String reason) {
    return fields(
        "value",
        str(value),
        "currency",
        currency,
        "unit",
        unit,
        "status",
        status,
        "reason",
        reason);
  }

  private static String text(Map<String, Object> row, String key) {
    return Objects.toString(row.get(key), "");
  }

  private static String nullable(Map<String, Object> row, String key) {
    Object value = row.get(key);
    return value == null ? null : value.toString();
  }

  private static BigDecimal number(BigDecimal value) {
    return value == null ? BigDecimal.ZERO : value;
  }

  private static BigDecimal number(Map<String, Object> row, String key) {
    Object value = row.get(key);
    return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
  }

  private static Instant instant(Object value) {
    if (value == null) return null;
    if (value instanceof Instant i) return i;
    if (value instanceof OffsetDateTime t) return t.toInstant();
    return Instant.parse(value.toString());
  }
}
