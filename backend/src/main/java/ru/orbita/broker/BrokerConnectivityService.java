package ru.orbita.broker;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.orbita.broker.BrokerConnectivityRepository.State;
import ru.orbita.control.OrbitaProperties;
import ru.orbita.notifications.NotificationPublisher;
import ru.orbita.notifications.NotificationService;

/** Durable connectivity transitions; observation/qualification/trading gates remain independent. */
@Service
public final class BrokerConnectivityService implements BrokerConnectivityEvents {
  private final BrokerConnectivityRepository repository;
  private final TransactionTemplate transactions;
  private final NotificationPublisher publisher;
  private final NotificationService notifications;
  private final Clock clock;
  private final boolean restoredProcess;
  private final UUID session = UUID.randomUUID();

  public BrokerConnectivityService(
      BrokerConnectivityRepository repository,
      TransactionTemplate transactions,
      NotificationPublisher publisher,
      NotificationService notifications,
      Clock clock,
      OrbitaProperties properties) {
    this.repository = repository;
    this.transactions = transactions;
    this.publisher = publisher;
    this.notifications = notifications;
    this.clock = clock;
    this.restoredProcess = properties.restored();
  }

  public record Status(
      boolean disconnected, Instant lostAt, UUID lossNotificationId, Instant lastRecoveredAt) {}

  @Override
  public void connectionLost(Cause cause) {
    if (cause == null) throw new IllegalArgumentException("Typed connection-loss cause required");
    durable(
        "connection loss",
        () -> {
          var state = current();
          if (state.notice() != null) return null;
          Instant at = clock.instant();
          UUID id =
              publisher.publish(
                  "BROKER_CONNECTION_LOST",
                  null,
                  at,
                  "Потеря связи с брокером. Причина: " + cause.ownerText() + ".");
          repository.markLost(id, at);
          return null;
        });
  }

  @Override
  public void readSucceeded() {
    durable(
        "successful broker read",
        () -> {
          var state = current();
          if (state.notice() == null) return null;
          Instant at = clock.instant();
          // Resolve locks the outbox row and decides pending/in-flight/delivered atomically.
          String mode = repository.controlMode();
          notifications.resolve(
              state.notice(),
              at,
              "Связь с брокером восстановлена. Текущий режим: "
                  + modeText(mode)
                  + " ("
                  + mode
                  + ").",
              "BROKER_CONNECTION_RESTORED");
          repository.markRecovered(at);
          return null;
        });
  }

  @Override
  public void restoredCopyOpened() {
    durable(
        "restored connectivity state",
        () -> {
          // Test/maintenance truncation and a newly migrated restored copy may not retain the
          // singleton.
          repository.ensureState();
          resetRestored(lock());
          return null;
        });
  }

  public Status status() {
    return durable(
        "connectivity status",
        () -> {
          var state = current();
          return new Status(
              state.notice() != null, state.lostAt(), state.notice(), state.recoveredAt());
        });
  }

  private State current() {
    var state = lock();
    // Scheduled read callbacks can precede ApplicationReady/control restoration on startup.
    if (restoredProcess && !session.equals(state.restoreSession())) return resetRestored(state);
    return state;
  }

  private State resetRestored(State state) {
    notifications.ignoreRestoredQueue();
    if (state.notice() != null)
      repository.appendRestoreJournal(
          clock.instant(),
          "Сведения о потере связи из восстановленной копии не переотправляются. Идентификатор: "
              + state.notice());
    repository.resetRestored(session);
    return new State(null, null, null, session);
  }

  private State lock() {
    return repository.lock();
  }

  private <T> T durable(String operation, Supplier<T> work) {
    try {
      return transactions.execute(_ -> work.get());
    } catch (BrokerPersistenceFailure failure) {
      throw failure;
    } catch (RuntimeException failure) {
      throw new BrokerPersistenceFailure(operation, failure);
    }
  }

  private static String modeText(String mode) {
    return switch (mode) {
      case "NOT_STARTED" -> "Не запущено";
      case "SHADOW" -> "Теневой режим";
      case "AUTOMATIC" -> "Автоматическая отправка";
      case "STOPPING" -> "Останавливается";
      case "STOPPED" -> "Остановлено";
      case "RESTORED" -> "Восстановленная копия";
      default -> "Неизвестный режим";
    };
  }
}
