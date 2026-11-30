package ru.orbita.copy;

import java.math.BigDecimal;
import java.time.Instant;

/** Domain state without ORM dependencies; repository-owned instances stay in their transaction. */
public class MirrorPosition {
  String instrumentId;
  long copiedLots;
  long manualLots;
  BigDecimal brokerLots;
  Instant brokerReadAt;
  boolean brokerInventoryQualified;

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  public long getCopiedLots() {
    return copiedLots;
  }

  public void setCopiedLots(long value) {
    copiedLots = value;
  }

  public long getManualLots() {
    return manualLots;
  }

  public void setManualLots(long value) {
    manualLots = value;
  }

  public BigDecimal getBrokerLots() {
    return brokerLots;
  }

  public void setBrokerLots(BigDecimal value) {
    brokerLots = value;
  }

  public Instant getBrokerReadAt() {
    return brokerReadAt;
  }

  public void setBrokerReadAt(Instant value) {
    brokerReadAt = value;
  }

  public boolean getBrokerInventoryQualified() {
    return brokerInventoryQualified;
  }

  public void setBrokerInventoryQualified(boolean value) {
    brokerInventoryQualified = value;
  }

  public MirrorPosition() {}

  MirrorPosition(String id) {
    instrumentId = id;
  }

  public record View(
      String instrumentId,
      long copiedLots,
      long manualLots,
      @com.fasterxml.jackson.annotation.JsonFormat(
              shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
          BigDecimal brokerLots,
      Instant brokerReadAt,
      boolean brokerInventoryQualified) {}

  public View view() {
    return new View(
        instrumentId, copiedLots, manualLots, brokerLots, brokerReadAt, brokerInventoryQualified);
  }
}
