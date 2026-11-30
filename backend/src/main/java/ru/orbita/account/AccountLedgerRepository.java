package ru.orbita.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Local trading facts read by account projections, within the caller's snapshot. */
public interface AccountLedgerRepository {
  record Intent(
      String id,
      String executionId,
      String instrumentId,
      String side,
      String brokerOrderId,
      String status,
      String currency,
      String reason,
      BigDecimal lots,
      BigDecimal requestedLots,
      BigDecimal executedLots,
      BigDecimal skippedLots,
      BigDecimal limitPrice,
      Instant sentAt,
      Instant createdAt,
      String retryOf,
      boolean cancellationPending) {}

  record SourceExecution(
      String id,
      String instrumentId,
      String side,
      BigDecimal lots,
      BigDecimal coefficient,
      String disposition,
      Instant executedAt) {}

  record Position(
      String instrumentId,
      BigDecimal copiedLots,
      BigDecimal manualLots,
      boolean brokerInventoryQualified) {}

  record InstrumentState(String instrumentId, String reason, boolean paused, boolean waiting) {}

  record Receipt(
      String id, String instrumentId, String side, BigDecimal lots, Instant executedAt) {}

  record Fill(
      String intentId,
      String tradeId,
      BigDecimal price,
      BigDecimal lots,
      String currency,
      Instant executedAt) {}

  record SkipJournalEntry(long id, String instrument, String detail) {}

  record JournalEntry(
      long id, Instant occurredAt, String category, String instrument, String detail) {}

  List<Receipt> receipts();

  List<Fill> fills();

  List<InstrumentState> states();

  List<Position> positions();

  List<SourceExecution> sources();

  List<Intent> intents();

  List<SkipJournalEntry> skippedExecutions();

  Optional<JournalEntry> journal(long id);

  Optional<String> latestJournalId(String instrument, String detail);

  String localRevision();
}
