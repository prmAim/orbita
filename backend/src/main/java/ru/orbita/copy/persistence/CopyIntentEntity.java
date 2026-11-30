package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.copy.CopyIntent;

/** Property access tracks changes to the owned domain state in the caller persistence context. */
@Entity(name = "CopyIntent")
@Table(name = "copy_intent")
public class CopyIntentEntity {
  private final CopyIntent state;
  private long version;

  protected CopyIntentEntity() {
    state = new CopyIntent();
  }

  public CopyIntentEntity(CopyIntent state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public CopyIntent state() {
    return state;
  }

  public static CopyIntent domain(CopyIntentEntity row) {
    return row == null ? null : row.state();
  }

  @Id
  public UUID getId() {
    return state.getId();
  }

  public void setId(UUID value) {
    state.setId(value);
  }

  @Version
  public long getVersion() {
    return version;
  }

  public void setVersion(long value) {
    version = value;
  }

  @Column(nullable = false)
  public String getExecutionId() {
    return state.getExecutionId();
  }

  public void setExecutionId(String value) {
    state.setExecutionId(value);
  }

  @Column(nullable = false)
  public String getInstrumentId() {
    return state.getInstrumentId();
  }

  public void setInstrumentId(String value) {
    state.setInstrumentId(value);
  }

  @Column(nullable = false)
  public String getSourceOrderId() {
    return state.getSourceOrderId();
  }

  public void setSourceOrderId(String value) {
    state.setSourceOrderId(value);
  }

  @Column(nullable = false)
  public String getSide() {
    return state.getSide();
  }

  public void setSide(String value) {
    state.setSide(value);
  }

  @Column(nullable = false)
  public String getCurrency() {
    return state.getCurrency();
  }

  public void setCurrency(String value) {
    state.setCurrency(value);
  }

  @Column(nullable = false)
  public long getLots() {
    return state.getLots();
  }

  public void setLots(long value) {
    state.setLots(value);
  }

  @Column(nullable = false, precision = 38, scale = 9)
  public BigDecimal getReferencePrice() {
    return state.getReferencePrice();
  }

  public void setReferencePrice(BigDecimal value) {
    state.setReferencePrice(value);
  }

  @Column(nullable = false)
  public Instant getExecutedAt() {
    return state.getExecutedAt();
  }

  public void setExecutedAt(Instant value) {
    state.setExecutedAt(value);
  }

  @Column(nullable = false)
  public Instant getCreatedAt() {
    return state.getCreatedAt();
  }

  public void setCreatedAt(Instant value) {
    state.setCreatedAt(value);
  }

  @Column(nullable = false)
  public String getStatus() {
    return state.getStatus();
  }

  public void setStatus(String value) {
    state.setStatus(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getLimitPrice() {
    return state.getLimitPrice();
  }

  public void setLimitPrice(BigDecimal value) {
    state.setLimitPrice(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getReservedMoney() {
    return state.getReservedMoney();
  }

  public void setReservedMoney(BigDecimal value) {
    state.setReservedMoney(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getCommissionReserve() {
    return state.getCommissionReserve();
  }

  public void setCommissionReserve(BigDecimal value) {
    state.setCommissionReserve(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getBuyPrincipalPerLot() {
    return state.getBuyPrincipalPerLot();
  }

  public void setBuyPrincipalPerLot(BigDecimal value) {
    state.setBuyPrincipalPerLot(value);
  }

  public long getReservedLots() {
    return state.getReservedLots();
  }

  public void setReservedLots(long value) {
    state.setReservedLots(value);
  }

  public long getExecutedLots() {
    return state.getExecutedLots();
  }

  public void setExecutedLots(long value) {
    state.setExecutedLots(value);
  }

  public long getSkippedLots() {
    return state.getSkippedLots();
  }

  public void setSkippedLots(long value) {
    state.setSkippedLots(value);
  }

  public String getBrokerOrderId() {
    return state.getBrokerOrderId();
  }

  public void setBrokerOrderId(String value) {
    state.setBrokerOrderId(value);
  }

  public Instant getSentAt() {
    return state.getSentAt();
  }

  public void setSentAt(Instant value) {
    state.setSentAt(value);
  }

  public Instant getDeadline() {
    return state.getDeadline();
  }

  public void setDeadline(Instant value) {
    state.setDeadline(value);
  }

  public boolean getDeadlineReliable() {
    return state.getDeadlineReliable();
  }

  public void setDeadlineReliable(boolean value) {
    state.setDeadlineReliable(value);
  }

  public String getReason() {
    return state.getReason();
  }

  public void setReason(String value) {
    state.setReason(value);
  }

  public boolean getFullClose() {
    return state.getFullClose();
  }

  public void setFullClose(boolean value) {
    state.setFullClose(value);
  }

  public String getRecoveryFirstBuy() {
    return state.getRecoveryFirstBuy();
  }

  public void setRecoveryFirstBuy(String value) {
    state.setRecoveryFirstBuy(value);
  }

  public String getRecoverySecondBuy() {
    return state.getRecoverySecondBuy();
  }

  public void setRecoverySecondBuy(String value) {
    state.setRecoverySecondBuy(value);
  }

  public long getRecoveryFirstTarget() {
    return state.getRecoveryFirstTarget();
  }

  public void setRecoveryFirstTarget(long value) {
    state.setRecoveryFirstTarget(value);
  }

  public long getRecoverySecondTarget() {
    return state.getRecoverySecondTarget();
  }

  public void setRecoverySecondTarget(long value) {
    state.setRecoverySecondTarget(value);
  }

  public boolean getAcceptanceAttempt() {
    return state.getAcceptanceAttempt();
  }

  public void setAcceptanceAttempt(boolean value) {
    state.setAcceptanceAttempt(value);
  }

  public boolean getAcceptanceOrderReconciled() {
    return state.getAcceptanceOrderReconciled();
  }

  public void setAcceptanceOrderReconciled(boolean value) {
    state.setAcceptanceOrderReconciled(value);
  }

  public boolean getAcceptanceReconciled() {
    return state.getAcceptanceReconciled();
  }

  public void setAcceptanceReconciled(boolean value) {
    state.setAcceptanceReconciled(value);
  }

  public long getRequestedLots() {
    return state.getRequestedLots();
  }

  public void setRequestedLots(long value) {
    state.setRequestedLots(value);
  }

  public long getPrioritySequence() {
    return state.getPrioritySequence();
  }

  public void setPrioritySequence(long value) {
    state.setPrioritySequence(value);
  }

  public boolean getCancellationPending() {
    return state.getCancellationPending();
  }

  public void setCancellationPending(boolean value) {
    state.setCancellationPending(value);
  }

  public java.util.UUID getUnknownNotification() {
    return state.getUnknownNotification();
  }

  public void setUnknownNotification(java.util.UUID value) {
    state.setUnknownNotification(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getPermittedRubLimit() {
    return state.getPermittedRubLimit();
  }

  public void setPermittedRubLimit(BigDecimal value) {
    state.setPermittedRubLimit(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getFirstBestOpposite() {
    return state.getFirstBestOpposite();
  }

  public void setFirstBestOpposite(BigDecimal value) {
    state.setFirstBestOpposite(value);
  }

  public UUID getRetryOf() {
    return state.getRetryOf();
  }

  public void setRetryOf(UUID value) {
    state.setRetryOf(value);
  }

  public UUID getConsumedPermitId() {
    return state.getConsumedPermitId();
  }

  public void setConsumedPermitId(UUID value) {
    state.setConsumedPermitId(value);
  }

  public long getConsumedPermitEpoch() {
    return state.getConsumedPermitEpoch();
  }

  public void setConsumedPermitEpoch(long value) {
    state.setConsumedPermitEpoch(value);
  }

  public long getControlGeneration() {
    return state.getControlGeneration();
  }

  public void setControlGeneration(long value) {
    state.setControlGeneration(value);
  }

  public Instant getPermittedIssuedAt() {
    return state.getPermittedIssuedAt();
  }

  public void setPermittedIssuedAt(Instant value) {
    state.setPermittedIssuedAt(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getActualCommission() {
    return state.getActualCommission();
  }

  public void setActualCommission(BigDecimal value) {
    state.setActualCommission(value);
  }
}
