package ru.orbita.notifications;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.notifications.NotificationRepository.Stale;

@Service
public class NotificationService implements NotificationPublisher {
  private static final DateTimeFormatter MOSCOW =
      DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss 'МСК'").withZone(ZoneId.of("Europe/Moscow"));
  private static final Duration[] INTERVALS = {
    Duration.ofMinutes(1),
    Duration.ofMinutes(2),
    Duration.ofMinutes(15),
    Duration.ofHours(1),
    Duration.ofHours(24)
  };
  private final NotificationRepository repository;
  private final TransactionTemplate transactions;
  private final TelegramTransport transport;
  private final Clock clock;
  private final ru.orbita.runtime.ApplicationReadiness readiness;

  public NotificationService(
      NotificationRepository repository,
      TransactionTemplate transactions,
      TelegramTransport transport,
      Clock clock,
      ru.orbita.runtime.ApplicationReadiness readiness) {
    this.repository = repository;
    this.transactions = transactions;
    this.transport = transport;
    this.clock = clock;
    this.readiness = readiness;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public UUID publish(String category, String instrument, Instant occurredAt, String ownerText) {
    if (ownerText == null || ownerText.isBlank() || ownerText.length() > 3000)
      throw new IllegalArgumentException(
          "Текст уведомления должен содержать от 1 до 3000 символов");
    UUID id = UUID.randomUUID();
    String text =
        ownerText + "\n" + MOSCOW.format(occurredAt) + "\nИдентификатор уведомления: " + id;
    Long journal =
        repository.appendJournal(occurredAt, "NOTIFICATION_" + category, instrument, text);
    repository.insert(
        id,
        category,
        Objects.requireNonNullElse(instrument, ""),
        occurredAt,
        journal,
        clock.instant());
    return id;
  }

  public void deliverDue() {
    if (!readiness.initialized()) return;
    Claim recovered = recoverInterrupted(null);
    if (recovered != null) {
      deliver(recovered);
      return;
    }
    Claim claim = transactions.execute(status -> claim(null, "AUTOMATIC"));
    if (claim != null) deliver(claim);
  }

  public View retryNow(UUID id) {
    if (!readiness.initialized()) return get(id);
    Claim recovered = recoverInterrupted(id);
    if (recovered != null) {
      deliver(recovered);
      return get(id);
    }
    Claim claim = transactions.execute(status -> claim(id, "MANUAL"));
    if (claim != null) {
      Claim overdue = deliver(claim);
      if (overdue != null) deliver(overdue);
    }
    return get(id);
  }

  public static String formatTime(Instant at) {
    return MOSCOW.format(at);
  }

  /** Adds a pause end to its undelivered error message while keeping the outbox schedule. */
  @Transactional
  public boolean annotateUndelivered(UUID id, Instant at, String ownerText) {
    if (id == null) throw new IllegalArgumentException("Notification ID required");
    if (at == null) throw new IllegalArgumentException("Annotation time required");
    if (ownerText == null || ownerText.isBlank() || ownerText.length() > 1000)
      throw new IllegalArgumentException("Annotation must contain 1 to 1000 characters");

    var rows = repository.lock(id);
    if (rows.isEmpty()) return false;
    var event = rows.getFirst();
    if (event.resolvedAt() != null
        || !(event.status().equals("PENDING") || event.status().equals("SENDING"))) return false;
    String marker = "\nИдентификатор уведомления:";
    String updated = event.text();
    if (!updated.contains(ownerText)) {
      if (!updated.contains(marker)) return false;
      updated = updated.replace(marker, "\n" + ownerText + marker);
      if (repository.updateText(event.id(), updated) != 1) return false;
    }
    return repository.annotate(id, at, ownerText) == 1;
  }

  private Claim claim(UUID requested, String kind) {
    Instant now = clock.instant();
    var rows = repository.lockCandidate(requested, kind.equals("AUTOMATIC"), now);
    if (rows.isEmpty()) return null;
    var event = rows.getFirst();
    if (!event.status().equals("PENDING")
        || (event.telegramBlockUntil() != null && event.telegramBlockUntil().isAfter(now)))
      return null;
    UUID attempt = UUID.randomUUID();
    repository.markSending(event.id(), attempt, now, kind);
    repository.insertAttempt(attempt, event.id(), kind, now, event.text());
    return new Claim(event.id(), attempt, kind, event.text());
  }

  private Claim deliver(Claim claim) {
    TelegramTransport.Result result;
    try {
      result = transport.send(claim.text());
    } catch (RuntimeException exception) {
      result = TelegramTransport.Result.noResponse();
    }
    return complete(claim, result);
  }

  private Claim complete(Claim claim, TelegramTransport.Result result) {
    return transactions.execute(
        status -> {
          var rows = repository.lockSending(claim.id(), claim.attempt());
          if (rows.isEmpty()) return null;
          var event = rows.getFirst();
          Instant now = clock.instant();
          String currentText = repository.currentText(claim.id());
          int failures = event.automaticFailures();
          boolean automatic = claim.kind().equals("AUTOMATIC");
          if (automatic && result.outcome() == TelegramTransport.Outcome.FAILURE) failures++;
          Instant next = event.nextAttemptAt();
          if (automatic) next = now.plus(interval(failures));
          Instant blocked = event.telegramBlockUntil();
          if (!result.retryAfter().isZero()) {
            blocked = now.plus(result.retryAfter());
            if (next == null || blocked.isAfter(next)) next = blocked;
          }
          boolean success = result.outcome() == TelegramTransport.Outcome.SUCCESS;
          boolean retryAnnotated =
              success
                  && event.resolvedAt() != null
                  && !claim.text().equals(currentText)
                  && event.retryAnnotatedNotificationOnCompletion();
          if (success
              && event.resolvedAt() != null
              && !claim.text().equals(currentText)
              && !retryAnnotated) {
            // The original payload actually arrived; preserve it in the journal and emit the
            // resolution once when it was not already published separately.
            repository.updateText(claim.id(), claim.text());
            publish(
                event.resolutionCategory(),
                event.instrument(),
                event.resolvedAt(),
                Objects.requireNonNullElse(
                    event.resolutionText(),
                    event.instrument() + ": сверка завершена, временная блокировка снята."));
          }
          repository.completeAttempt(
              claim.attempt(), now, result.outcome().name(), result.detail());
          repository.complete(
              claim.id(),
              success && !retryAnnotated ? "DELIVERED" : "PENDING",
              failures,
              retryAnnotated ? now : success ? null : next,
              blocked,
              result.detail());
          return automatic ? null : claim(claim.id(), "AUTOMATIC");
        });
  }

  /** A process can die after Telegram received a message. Retain the ID and record uncertainty. */
  private Claim recoverInterrupted(UUID requested) {
    return transactions.execute(
        status -> {
          Instant now = clock.instant();
          Instant cutoff = now.minusSeconds(10);
          var overdueManual = repository.lockOverdueManual(requested, now, cutoff);
          if (!overdueManual.isEmpty()) {
            Stale row = overdueManual.getFirst();
            recover(row, now);
            return claim(row.id(), "AUTOMATIC");
          }

          var stale = repository.lockInterrupted(requested, now, cutoff);
          for (var row : stale) {
            recover(row, now);
          }
          return null;
        });
  }

  private void recover(Stale row, Instant now) {
    Instant next = row.kind().equals("MANUAL") ? row.next() : now.plus(interval(row.failures()));
    repository.interruptAttempt(row.attempt(), now);
    repository.reschedule(row.id(), next);
  }

  /** Resolve exactly one block. Undelivered notification gets both facts under its original ID. */
  @Transactional
  public void resolve(UUID id, Instant at, String ownerText) {
    resolve(id, at, ownerText, "RESOLVED");
  }

  @Transactional
  public void resolve(UUID id, Instant at, String ownerText, String resolutionCategory) {
    if (resolutionCategory == null || resolutionCategory.isBlank())
      throw new IllegalArgumentException("Resolution category required");
    var event = repository.lock(id).stream().findFirst().orElseThrow();
    if (event.resolvedAt() != null || event.status().equals("IGNORED")) return;
    String text = ownerText + "\n" + MOSCOW.format(at);
    if (event.status().equals("DELIVERED"))
      publish(resolutionCategory, event.instrument(), at, ownerText);
    else
      repository.updateText(
          id,
          event
              .text()
              .replace(
                  "\nИдентификатор уведомления:", "\n" + text + "\nИдентификатор уведомления:"));
    repository.resolve(id, at, ownerText, resolutionCategory);
  }

  @Transactional
  public int ignoreRestoredQueue() {
    repository.ignoreOpenAttempts(clock.instant());
    return repository.ignorePending();
  }

  public View get(UUID id) {
    return repository.find(id).stream().map(NotificationService::view).findFirst().orElseThrow();
  }

  public List<View> list(int limit) {
    return repository.list(Math.clamp(limit, 1, 200)).stream()
        .map(NotificationService::view)
        .toList();
  }

  public List<Attempt> attempts(UUID id) {
    return repository.attempts(id).stream()
        .map(
            a ->
                new Attempt(
                    a.id(),
                    a.kind(),
                    a.startedAt(),
                    a.completedAt(),
                    a.result(),
                    a.detail(),
                    a.payload()))
        .toList();
  }

  private static Duration interval(int failures) {
    return INTERVALS[Math.clamp(failures - 1, 0, INTERVALS.length - 1)];
  }

  private static View view(NotificationRepository.Event e) {
    return new View(
        e.id(),
        e.category(),
        e.instrument(),
        e.text(),
        e.status(),
        e.automaticFailures(),
        e.nextAttemptAt(),
        e.telegramBlockUntil(),
        e.lastResult(),
        e.resolvedAt(),
        e.resolutionText(),
        e.resolutionCategory(),
        e.retryAnnotatedNotificationOnCompletion());
  }

  private record Claim(UUID id, UUID attempt, String kind, String text) {}

  public record View(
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

  public record Attempt(
      UUID id,
      String kind,
      Instant startedAt,
      Instant completedAt,
      String result,
      String detail,
      String payload) {}
}
