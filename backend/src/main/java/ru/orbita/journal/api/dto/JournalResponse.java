package ru.orbita.journal.api.dto;

import java.time.Instant;
import ru.orbita.journal.JournalEntry;

public record JournalResponse(
    long id, Instant occurredAt, String category, String instrument, String detail) {
  public static JournalResponse from(JournalEntry.View value) {
    return new JournalResponse(
        value.id(), value.occurredAt(), value.category(), value.instrument(), value.detail());
  }
}
