package ru.orbita.control.persistence;

import jakarta.persistence.*;
import ru.orbita.control.InstrumentState;

/**
 * Property access preserves dirty checking of the owned domain state, including query auto-flush.
 */
@Entity(name = "InstrumentState")
@Table(name = "instrument_state")
public class InstrumentStateEntity {
  private final InstrumentState state = new InstrumentState(null);

  @Id
  public String getInstrumentId() {
    return state.getInstrumentId();
  }

  public void setInstrumentId(String value) {
    state.setInstrumentId(value);
  }

  private long version;

  @Version
  public long getVersion() {
    return version;
  }

  public void setVersion(long value) {
    version = value;
  }

  public boolean getPaused() {
    return state.getPaused();
  }

  public void setPaused(boolean value) {
    state.setPaused(value);
  }

  public boolean getWaiting() {
    return state.getWaiting();
  }

  public void setWaiting(boolean value) {
    state.setWaiting(value);
  }

  public boolean getReconciled() {
    return state.getReconciled();
  }

  public void setReconciled(boolean value) {
    state.setReconciled(value);
  }

  public String getReason() {
    return state.getReason();
  }

  public void setReason(String value) {
    state.setReason(value);
  }

  public InstrumentStateEntity(String id) {
    state.setInstrumentId(id);
  }

  protected InstrumentStateEntity() {}

  @Transient
  public InstrumentState state() {
    return state;
  }
}
