package ru.orbita.notifications.api.dto;

import java.time.Instant;
import java.util.UUID;
import ru.orbita.notifications.NotificationService;

public record NotificationResponse(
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
    boolean retryAnnotatedNotificationOnCompletion) {
  public static NotificationResponse from(NotificationService.View value) {
    return new NotificationResponse(
        value.id(),
        value.category(),
        value.instrument(),
        value.text(),
        value.status(),
        value.automaticFailures(),
        value.nextAttemptAt(),
        value.telegramBlockUntil(),
        value.lastResult(),
        value.resolvedAt(),
        value.resolutionText(),
        value.resolutionCategory(),
        value.retryAnnotatedNotificationOnCompletion());
  }
}
