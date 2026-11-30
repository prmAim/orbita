package ru.orbita.notifications;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Outbox persistence. Mutations and lock operations participate in the caller's transaction;
 * scheduling, outcome decisions and transport calls belong to the application service.
 */
public interface NotificationRepository {
  long appendJournal(Instant occurredAt, String category, String instrument, String text);

  void insert(
      UUID id, String category, String instrument, Instant occurredAt, long journal, Instant next);

  List<Event> lock(UUID id);

  int updateText(UUID id, String text);

  int annotate(UUID id, Instant at, String ownerText);

  /** Selects at most one candidate, skipping locked rows; manual selection ignores its deadline. */
  List<Event> lockCandidate(UUID requested, boolean automatic, Instant now);

  void markSending(UUID id, UUID attempt, Instant now, String kind);

  void insertAttempt(UUID attempt, UUID id, String kind, Instant now, String text);

  List<Event> lockSending(UUID id, UUID attempt);

  String currentText(UUID id);

  void completeAttempt(UUID attempt, Instant now, String outcome, String detail);

  void complete(UUID id, String status, int failures, Instant next, Instant blocked, String detail);

  /** Waits for an overdue manual claim's row lock to preserve its priority over older events. */
  List<Stale> lockOverdueManual(UUID requested, Instant now, Instant cutoff);

  List<Stale> lockInterrupted(UUID requested, Instant now, Instant cutoff);

  void interruptAttempt(UUID attempt, Instant now);

  void reschedule(UUID id, Instant next);

  void resolve(UUID id, Instant at, String ownerText, String resolutionCategory);

  void ignoreOpenAttempts(Instant now);

  int ignorePending();

  List<Event> find(UUID id);

  List<Event> list(int limit);

  List<AttemptRecord> attempts(UUID id);

  record Event(
      UUID id,
      String category,
      String instrument,
      String text,
      String status,
      int automaticFailures,
      Instant nextAttemptAt,
      Instant telegramBlockUntil,
      String lastResult,
      Instant resolvedAt,
      String resolutionText,
      String resolutionCategory,
      boolean retryAnnotatedNotificationOnCompletion) {}

  record AttemptRecord(
      UUID id,
      String kind,
      Instant startedAt,
      Instant completedAt,
      String result,
      String detail,
      String payload) {}

  record Stale(UUID id, UUID attempt, String kind, int failures, Instant next) {}
}
