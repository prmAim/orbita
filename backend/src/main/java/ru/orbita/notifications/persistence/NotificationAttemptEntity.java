package ru.orbita.notifications.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity(name = "NotificationAttempt")
@Table(name = "notification_attempt")
public class NotificationAttemptEntity {
  @Id
  @Column(name = "id")
  UUID id;

  @Column(name = "notification_id")
  UUID notificationId;

  @Column(name = "kind", columnDefinition = "text")
  String kind;

  @Column(name = "started_at")
  Instant startedAt;

  @Column(name = "completed_at")
  Instant completedAt;

  @Column(name = "result", columnDefinition = "text")
  String result;

  @Column(name = "detail", columnDefinition = "text")
  String detail;

  @Column(name = "payload", columnDefinition = "text")
  String payload;
}
