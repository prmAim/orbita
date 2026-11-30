package ru.orbita.copy;

import java.time.Instant;

public class IncomingReceipt {
  String id;

  Instant firstReceived;

  Instant firstEarliest;
  Instant firstLatest;

  public IncomingReceipt() {}

  IncomingReceipt(String id, Instant at) {
    this.id = id;
    firstReceived = at;
  }

  public String getId() {
    return id;
  }

  public void setId(String value) {
    id = value;
  }

  public Instant getFirstReceived() {
    return firstReceived;
  }

  public void setFirstReceived(Instant value) {
    firstReceived = value;
  }

  public Instant getFirstEarliest() {
    return firstEarliest;
  }

  public void setFirstEarliest(Instant value) {
    firstEarliest = value;
  }

  public Instant getFirstLatest() {
    return firstLatest;
  }

  public void setFirstLatest(Instant value) {
    firstLatest = value;
  }
}
