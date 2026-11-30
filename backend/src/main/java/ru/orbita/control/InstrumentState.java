package ru.orbita.control;

/**
 * Mutable domain state, independent of persistence; keep transaction-bound instances within their
 * scenario.
 */
public class InstrumentState {
  String instrumentId;

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  boolean paused;

  public boolean getPaused() {
    return paused;
  }

  public void setPaused(boolean value) {
    paused = value;
  }

  boolean waiting;

  public boolean getWaiting() {
    return waiting;
  }

  public void setWaiting(boolean value) {
    waiting = value;
  }

  boolean reconciled;

  public boolean getReconciled() {
    return reconciled;
  }

  public void setReconciled(boolean value) {
    reconciled = value;
  }

  String reason;

  public String getReason() {
    return reason;
  }

  public void setReason(String value) {
    reason = value;
  }

  public InstrumentState(String id) {
    instrumentId = id;
  }
}
