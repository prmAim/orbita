package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import ru.orbita.copy.SourceExecutionState;

/** Property access preserves identity, dirty checking and the existing flush ordering. */
@Entity(name = "SourceExecutionEntity")
@Table(
    name = "source_execution",
    uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "trade_id"}))
public class SourceExecutionEntity {
  private final SourceExecutionState state;

  protected SourceExecutionEntity() {
    state = new SourceExecutionState();
  }

  public SourceExecutionEntity(SourceExecutionState state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public SourceExecutionState state() {
    return state;
  }

  public static SourceExecutionState domain(SourceExecutionEntity row) {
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
  public String getAccountId() {
    return state.getAccountId();
  }

  public void setAccountId(String value) {
    state.setAccountId(value);
  }

  @Column(nullable = false)
  public String getTradeId() {
    return state.getTradeId();
  }

  public void setTradeId(String value) {
    state.setTradeId(value);
  }

  @Column(nullable = false)
  public String getSourceOrderId() {
    return state.getSourceOrderId();
  }

  public void setSourceOrderId(String value) {
    state.setSourceOrderId(value);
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

  @Column(nullable = false, precision = 38, scale = 9)
  public BigDecimal getLots() {
    return state.getLots();
  }

  public void setLots(BigDecimal value) {
    state.setLots(value);
  }

  @Column(nullable = false, precision = 38, scale = 9)
  public BigDecimal getPrice() {
    return state.getPrice();
  }

  public void setPrice(BigDecimal value) {
    state.setPrice(value);
  }

  @Column(nullable = false)
  public String getCurrency() {
    return state.getCurrency();
  }

  public void setCurrency(String value) {
    state.setCurrency(value);
  }

  public Instant getExecutedAt() {
    return state.getExecutedAt();
  }

  public void setExecutedAt(Instant value) {
    state.setExecutedAt(value);
  }

  @Column(nullable = false)
  public Instant getReceivedAt() {
    return state.getReceivedAt();
  }

  public void setReceivedAt(Instant value) {
    state.setReceivedAt(value);
  }

  @Column(precision = 100, scale = 50)
  public BigDecimal getCoefficient() {
    return state.getCoefficient();
  }

  public void setCoefficient(BigDecimal value) {
    state.setCoefficient(value);
  }

  @Column(precision = 200, scale = 0)
  public java.math.BigInteger getRatioNumerator() {
    return state.getRatioNumerator();
  }

  public void setRatioNumerator(java.math.BigInteger value) {
    state.setRatioNumerator(value);
  }

  @Column(precision = 200, scale = 0)
  public java.math.BigInteger getRatioDenominator() {
    return state.getRatioDenominator();
  }

  public void setRatioDenominator(java.math.BigInteger value) {
    state.setRatioDenominator(value);
  }

  @Column(precision = 160, scale = 100)
  public BigDecimal getContribution() {
    return state.getContribution();
  }

  public void setContribution(BigDecimal value) {
    state.setContribution(value);
  }

  @Column(nullable = false)
  public String getDisposition() {
    return state.getDisposition();
  }

  public void setDisposition(String value) {
    state.setDisposition(value);
  }

  public long getNewLots() {
    return state.getNewLots();
  }

  public void setNewLots(long value) {
    state.setNewLots(value);
  }

  public boolean getRequiresRecovery() {
    return state.getRequiresRecovery();
  }

  public void setRequiresRecovery(boolean value) {
    state.setRequiresRecovery(value);
  }

  public long getAcceptedSequence() {
    return state.getAcceptedSequence();
  }

  public void setAcceptedSequence(long value) {
    state.setAcceptedSequence(value);
  }

  public long getReceivedSequence() {
    return state.getReceivedSequence();
  }

  public void setReceivedSequence(long value) {
    state.setReceivedSequence(value);
  }
}
