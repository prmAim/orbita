package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import ru.orbita.copy.IncomingReceipt;

/** Property access preserves identity, dirty checking and the existing flush ordering. */
@Entity(name = "IncomingReceipt")
@Table(name = "incoming_receipt")
public class IncomingReceiptEntity {
  private final IncomingReceipt state;

  protected IncomingReceiptEntity() {
    state = new IncomingReceipt();
  }

  public IncomingReceiptEntity(IncomingReceipt state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public IncomingReceipt state() {
    return state;
  }

  public static IncomingReceipt domain(IncomingReceiptEntity row) {
    return row == null ? null : row.state();
  }

  @Id
  public String getId() {
    return state.getId();
  }

  public void setId(String value) {
    state.setId(value);
  }

  @Column(nullable = false)
  public Instant getFirstReceived() {
    return state.getFirstReceived();
  }

  public void setFirstReceived(Instant value) {
    state.setFirstReceived(value);
  }

  public Instant getFirstEarliest() {
    return state.getFirstEarliest();
  }

  public void setFirstEarliest(Instant value) {
    state.setFirstEarliest(value);
  }

  public Instant getFirstLatest() {
    return state.getFirstLatest();
  }

  public void setFirstLatest(Instant value) {
    state.setFirstLatest(value);
  }
}
