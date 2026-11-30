package ru.orbita.notifications.api.dto;

import java.time.Instant;
import java.util.UUID;
import ru.orbita.notifications.NotificationService;

public record NotificationAttemptResponse(
    UUID id,
    String kind,
    Instant startedAt,
    Instant completedAt,
    String result,
    String detail,
    String payload) {
  public static NotificationAttemptResponse from(NotificationService.Attempt value) {
    return new NotificationAttemptResponse(
        value.id(),
        value.kind(),
        value.startedAt(),
        value.completedAt(),
        value.result(),
        value.detail(),
        value.payload());
  }
}
