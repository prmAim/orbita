package ru.orbita.control.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import ru.orbita.control.ControlState;

/**
 * Property access preserves dirty checking of the owned domain state, including query auto-flush.
 */
@Entity(name = "ControlState")
@Table(name = "control_state")
public class ControlStateEntity {
  private final ControlState state = new ControlState();
  private int id = 1;

  @Id
  public int getId() {
    return id;
  }

  public void setId(int value) {
    id = value;
  }

  private long version;

  @Version
  public long getVersion() {
    return version;
  }

  public void setVersion(long value) {
    version = value;
  }

  @Column(nullable = false)
  public String getMode() {
    return state.getMode();
  }

  public void setMode(String value) {
    state.setMode(value);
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

  public Instant getObservationBoundary() {
    return state.getObservationBoundary();
  }

  public void setObservationBoundary(Instant value) {
    state.setObservationBoundary(value);
  }

  public Instant getResumeBoundary() {
    return state.getResumeBoundary();
  }

  public void setResumeBoundary(Instant value) {
    state.setResumeBoundary(value);
  }

  public boolean getObservationBoundaryTrusted() {
    return state.getObservationBoundaryTrusted();
  }

  public void setObservationBoundaryTrusted(boolean value) {
    state.setObservationBoundaryTrusted(value);
  }

  public boolean getResumeBoundaryTrusted() {
    return state.getResumeBoundaryTrusted();
  }

  public void setResumeBoundaryTrusted(boolean value) {
    state.setResumeBoundaryTrusted(value);
  }

  public Instant getAutomaticBoundary() {
    return state.getAutomaticBoundary();
  }

  public void setAutomaticBoundary(Instant value) {
    state.setAutomaticBoundary(value);
  }

  @Column(precision = 38, scale = 9)
  public BigDecimal getPermitLimit() {
    return state.getPermitLimit();
  }

  public void setPermitLimit(BigDecimal value) {
    state.setPermitLimit(value);
  }

  public Instant getPermitIssuedAt() {
    return state.getPermitIssuedAt();
  }

  public void setPermitIssuedAt(Instant value) {
    state.setPermitIssuedAt(value);
  }

  public UUID getPermitId() {
    return state.getPermitId();
  }

  public void setPermitId(UUID value) {
    state.setPermitId(value);
  }

  public long getPermitEpoch() {
    return state.getPermitEpoch();
  }

  public void setPermitEpoch(long value) {
    state.setPermitEpoch(value);
  }

  public boolean getObservationActivated() {
    return state.getObservationActivated();
  }

  public void setObservationActivated(boolean value) {
    state.setObservationActivated(value);
  }

  public UUID getActiveCapitalCandidateId() {
    return state.getActiveCapitalCandidateId();
  }

  public void setActiveCapitalCandidateId(UUID value) {
    state.setActiveCapitalCandidateId(value);
  }

  public boolean getFirstAcceptance() {
    return state.getFirstAcceptance();
  }

  public void setFirstAcceptance(boolean value) {
    state.setFirstAcceptance(value);
  }

  public boolean getLiveAccepted() {
    return state.getLiveAccepted();
  }

  public void setLiveAccepted(boolean value) {
    state.setLiveAccepted(value);
  }

  public boolean getReconciled() {
    return state.getReconciled();
  }

  public void setReconciled(boolean value) {
    state.setReconciled(value);
  }

  public boolean getFeedReady() {
    return state.getFeedReady();
  }

  public void setFeedReady(boolean value) {
    state.setFeedReady(value);
  }

  public String getShadowVersion() {
    return state.getShadowVersion();
  }

  public void setShadowVersion(String value) {
    state.setShadowVersion(value);
  }

  public boolean getShadowBuyChecked() {
    return state.getShadowBuyChecked();
  }

  public void setShadowBuyChecked(boolean value) {
    state.setShadowBuyChecked(value);
  }

  public boolean getShadowSellChecked() {
    return state.getShadowSellChecked();
  }

  public void setShadowSellChecked(boolean value) {
    state.setShadowSellChecked(value);
  }

  public boolean getRecalculationPaused() {
    return state.getRecalculationPaused();
  }

  public void setRecalculationPaused(boolean value) {
    state.setRecalculationPaused(value);
  }

  public UUID getAttemptId() {
    return state.getAttemptId();
  }

  public void setAttemptId(UUID value) {
    state.setAttemptId(value);
  }

  public String getAttemptKind() {
    return state.getAttemptKind();
  }

  public void setAttemptKind(String value) {
    state.setAttemptKind(value);
  }

  public long getGeneration() {
    return state.getGeneration();
  }

  public void setGeneration(long value) {
    state.setGeneration(value);
  }

  public LocalDate getCompletedDue() {
    return state.getCompletedDue();
  }

  public void setCompletedDue(LocalDate value) {
    state.setCompletedDue(value);
  }

  public Instant getRetryAt() {
    return state.getRetryAt();
  }

  public void setRetryAt(Instant value) {
    state.setRetryAt(value);
  }

  public String getLastError() {
    return state.getLastError();
  }

  public void setLastError(String value) {
    state.setLastError(value);
  }

  public Instant getPauseStartedAt() {
    return state.getPauseStartedAt();
  }

  public void setPauseStartedAt(Instant value) {
    state.setPauseStartedAt(value);
  }

  public UUID getRecalculationErrorNotificationId() {
    return state.getRecalculationErrorNotificationId();
  }

  public void setRecalculationErrorNotificationId(UUID value) {
    state.setRecalculationErrorNotificationId(value);
  }

  public Long getRecalculationPauseJournalBoundary() {
    return state.getRecalculationPauseJournalBoundary();
  }

  public void setRecalculationPauseJournalBoundary(Long value) {
    state.setRecalculationPauseJournalBoundary(value);
  }

  public int getFailedAttempts() {
    return state.getFailedAttempts();
  }

  public void setFailedAttempts(int value) {
    state.setFailedAttempts(value);
  }

  protected ControlStateEntity() {}

  @Transient
  public ControlState state() {
    return state;
  }
}
