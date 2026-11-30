package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import ru.orbita.copy.MirrorTradeReceipt;

/** Property access preserves identity, dirty checking and the existing flush ordering. */
@Entity(name = "MirrorTradeReceipt")
@Table(name = "mirror_trade_receipt")
public class MirrorTradeReceiptEntity {
  private final MirrorTradeReceipt state;

  protected MirrorTradeReceiptEntity() {
    state = new MirrorTradeReceipt();
  }

  public MirrorTradeReceiptEntity(MirrorTradeReceipt state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public MirrorTradeReceipt state() {
    return state;
  }

  public static MirrorTradeReceipt domain(MirrorTradeReceiptEntity row) {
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
  public String getInstrumentId() {
    return state.getInstrumentId();
  }

  public void setInstrumentId(String value) {
    state.setInstrumentId(value);
  }

  @Column(nullable = false)
  public String getSide() {
    return state.getSide();
  }

  public void setSide(String value) {
    state.setSide(value);
  }

  @Column(nullable = false)
  public long getLots() {
    return state.getLots();
  }

  public void setLots(long value) {
    state.setLots(value);
  }

  @Column(nullable = false)
  public Instant getExecutedAt() {
    return state.getExecutedAt();
  }

  public void setExecutedAt(Instant value) {
    state.setExecutedAt(value);
  }

  public long getManualLotsApplied() {
    return state.getManualLotsApplied();
  }

  public void setManualLotsApplied(long value) {
    state.setManualLotsApplied(value);
  }

  public long getCopiedLotsApplied() {
    return state.getCopiedLotsApplied();
  }

  public void setCopiedLotsApplied(long value) {
    state.setCopiedLotsApplied(value);
  }

  public String getSourceCycleId() {
    return state.getSourceCycleId();
  }

  public void setSourceCycleId(String value) {
    state.setSourceCycleId(value);
  }
}
