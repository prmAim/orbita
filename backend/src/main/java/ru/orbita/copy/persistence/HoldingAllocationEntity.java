package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import ru.orbita.copy.HoldingAllocation;

/** Property access preserves identity, dirty checking and the existing flush ordering. */
@Entity(name = "HoldingAllocation")
@Table(name = "holding_allocation")
public class HoldingAllocationEntity {
  private final HoldingAllocation state;

  protected HoldingAllocationEntity() {
    state = new HoldingAllocation();
  }

  public HoldingAllocationEntity(HoldingAllocation state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public HoldingAllocation state() {
    return state;
  }

  public static HoldingAllocation domain(HoldingAllocationEntity row) {
    return row == null ? null : row.state();
  }

  @Id
  public String getSourceExecutionId() {
    return state.getSourceExecutionId();
  }

  public void setSourceExecutionId(String value) {
    state.setSourceExecutionId(value);
  }

  @Column(nullable = false)
  public String getInstrumentId() {
    return state.getInstrumentId();
  }

  public void setInstrumentId(String value) {
    state.setInstrumentId(value);
  }

  public long getLots() {
    return state.getLots();
  }

  public void setLots(long value) {
    state.setLots(value);
  }
}
