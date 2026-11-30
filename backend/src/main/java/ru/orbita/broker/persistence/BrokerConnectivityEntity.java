package ru.orbita.broker.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.broker.BrokerConnectivityRepository.State;

@Entity(name = "BrokerConnectivity")
@Table(name = "broker_connectivity")
public class BrokerConnectivityEntity {
  @Id boolean singleton;

  @Column(name = "loss_notification_id")
  UUID lossNotificationId;

  @Column(name = "lost_at")
  Instant lostAt;

  @Column(name = "last_recovered_at")
  Instant lastRecoveredAt;

  @Column(name = "restore_session")
  UUID restoreSession;

  State state() {
    return new State(lossNotificationId, lostAt, lastRecoveredAt, restoreSession);
  }
}
