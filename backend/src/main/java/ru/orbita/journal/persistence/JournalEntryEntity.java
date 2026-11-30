package ru.orbita.journal.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import ru.orbita.journal.JournalEntry;

/** Keeps generated identity visible to the caller in the original transaction. */
@Entity(name = "JournalEntry")
@Table(name = "journal_entry")
public class JournalEntryEntity {
  private final JournalEntry state;

  protected JournalEntryEntity() {
    state = new JournalEntry();
  }

  public JournalEntryEntity(JournalEntry state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public JournalEntry state() {
    return state;
  }

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "journal_seq")
  @SequenceGenerator(name = "journal_seq", sequenceName = "journal_seq", allocationSize = 1)
  public long getId() {
    return state.getId();
  }

  public void setId(long value) {
    state.setId(value);
  }

  @Column(nullable = false)
  public Instant getOccurredAt() {
    return state.getOccurredAt();
  }

  public void setOccurredAt(Instant value) {
    state.setOccurredAt(value);
  }

  @Column(nullable = false)
  public String getCategory() {
    return state.getCategory();
  }

  public void setCategory(String value) {
    state.setCategory(value);
  }

  public String getInstrument() {
    return state.getInstrument();
  }

  public void setInstrument(String value) {
    state.setInstrument(value);
  }

  @Column(nullable = false, columnDefinition = "text")
  public String getDetail() {
    return state.getDetail();
  }

  public void setDetail(String value) {
    state.setDetail(value);
  }
}
