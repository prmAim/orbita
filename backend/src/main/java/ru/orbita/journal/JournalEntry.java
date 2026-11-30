package ru.orbita.journal;

import java.time.Instant;

public class JournalEntry {

  long id;

  Instant occurredAt;

  String category;

  String instrument;

  String detail;

  public JournalEntry() {}

  public JournalEntry(Instant time, String category, String instrument, String detail) {
    this.occurredAt = time;
    this.category = category;
    this.instrument = instrument;
    this.detail = detail;
  }

  public record View(
      long id, Instant occurredAt, String category, String instrument, String detail) {}

  public View view() {
    return new View(id, occurredAt, category, instrument, detail);
  }

  public long id() {
    return id;
  }

  public long getId() {
    return id;
  }

  public void setId(long value) {
    id = value;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }

  public void setOccurredAt(Instant value) {
    occurredAt = value;
  }

  public String getCategory() {
    return category;
  }

  public void setCategory(String value) {
    category = value;
  }

  public String getInstrument() {
    return instrument;
  }

  public void setInstrument(String value) {
    instrument = value;
  }

  public String getDetail() {
    return detail;
  }

  public void setDetail(String value) {
    detail = value;
  }
}
