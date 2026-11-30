package ru.orbita.broker;

import java.time.Instant;
import java.util.UUID;

/** Data access participating in the application service transaction. */
public interface BrokerConnectivityRepository {
  void markLost(UUID id, Instant at);

  String controlMode();

  void markRecovered(Instant at);

  void ensureState();

  void appendRestoreJournal(Instant at, String text);

  void resetRestored(UUID session);

  State lock();

  record State(UUID notice, Instant lostAt, Instant recoveredAt, UUID restoreSession) {}
}
