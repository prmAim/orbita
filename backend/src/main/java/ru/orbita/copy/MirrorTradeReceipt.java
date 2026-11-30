package ru.orbita.copy;

import java.time.Instant;

public class MirrorTradeReceipt {
  String id;

  String instrumentId;

  String side;

  long lots;

  Instant executedAt;

  long manualLotsApplied;
  long copiedLotsApplied;
  String sourceCycleId;

  public MirrorTradeReceipt() {}

  public String getId() {
    return id;
  }

  public void setId(String value) {
    id = value;
  }

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  public String getSide() {
    return side;
  }

  public void setSide(String value) {
    side = value;
  }

  public long getLots() {
    return lots;
  }

  public void setLots(long value) {
    lots = value;
  }

  public Instant getExecutedAt() {
    return executedAt;
  }

  public void setExecutedAt(Instant value) {
    executedAt = value;
  }

  public long getManualLotsApplied() {
    return manualLotsApplied;
  }

  public void setManualLotsApplied(long value) {
    manualLotsApplied = value;
  }

  public long getCopiedLotsApplied() {
    return copiedLotsApplied;
  }

  public void setCopiedLotsApplied(long value) {
    copiedLotsApplied = value;
  }

  public String getSourceCycleId() {
    return sourceCycleId;
  }

  public void setSourceCycleId(String value) {
    sourceCycleId = value;
  }
}
