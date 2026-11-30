package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import ru.orbita.copy.MirrorPosition;

/** Property access tracks changes to the owned domain state in the caller persistence context. */
@Entity(name = "MirrorPosition")
@Table(name = "mirror_position")
public class MirrorPositionEntity {
  private final MirrorPosition state;
  private long version;

  protected MirrorPositionEntity() {
    state = new MirrorPosition();
  }

  public MirrorPositionEntity(MirrorPosition state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public MirrorPosition state() {
    return state;
  }

  public static MirrorPosition domain(MirrorPositionEntity row) {
    return row == null ? null : row.state();
  }

  @Id
  public String getInstrumentId() {
    return state.getInstrumentId();
  }

  public void setInstrumentId(String value) {
    state.setInstrumentId(value);
  }

  @Version
  public long getVersion() {
    return version;
  }

  public void setVersion(long value) {
    version = value;
  }

  public long getCopiedLots() {
    return state.getCopiedLots();
  }

  public void setCopiedLots(long value) {
    state.setCopiedLots(value);
  }

  public long getManualLots() {
    return state.getManualLots();
  }

  public void setManualLots(long value) {
    state.setManualLots(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getBrokerLots() {
    return state.getBrokerLots();
  }

  public void setBrokerLots(BigDecimal value) {
    state.setBrokerLots(value);
  }

  public Instant getBrokerReadAt() {
    return state.getBrokerReadAt();
  }

  public void setBrokerReadAt(Instant value) {
    state.setBrokerReadAt(value);
  }

  public boolean getBrokerInventoryQualified() {
    return state.getBrokerInventoryQualified();
  }

  public void setBrokerInventoryQualified(boolean value) {
    state.setBrokerInventoryQualified(value);
  }
}
