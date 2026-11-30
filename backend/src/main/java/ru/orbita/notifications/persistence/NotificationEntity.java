package ru.orbita.notifications.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity(name = "Notification")
@Table(name = "notification")
public class NotificationEntity {
  @Id
  @Column(name = "id")
  UUID id;

  @Column(name = "category", columnDefinition = "text")
  String category;

  @Column(name = "instrument", columnDefinition = "text")
  String instrument;

  @Column(name = "occurred_at")
  Instant occurredAt;

  @Column(name = "journal_id")
  long journalId;

  @Column(name = "status", columnDefinition = "text")
  String status;

  @Column(name = "automatic_failures")
  int automaticFailures;

  @Column(name = "next_attempt_at")
  Instant nextAttemptAt;

  @Column(name = "telegram_block_until")
  Instant telegramBlockUntil;

  @Column(name = "claim_id")
  UUID claimId;

  @Column(name = "claim_started_at")
  Instant claimStartedAt;

  @Column(name = "claim_kind", columnDefinition = "text")
  String claimKind;

  @Column(name = "last_result", columnDefinition = "text")
  String lastResult;

  @Column(name = "resolved_at")
  Instant resolvedAt;

  @Column(name = "resolution_text", columnDefinition = "text")
  String resolutionText;

  @Column(name = "resolution_category", columnDefinition = "text")
  String resolutionCategory;

  @Column(name = "retry_annotated_notification_on_completion")
  boolean retryAnnotatedNotificationOnCompletion;

  @Column(name = "version")
  long version;
}
