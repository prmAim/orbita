package ru.orbita.control;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Mutable domain state, independent of persistence; keep transaction-bound instances within their
 * scenario.
 */
public class ControlState {
  String mode = "NOT_STARTED";

  public String getMode() {
    return mode;
  }

  public void setMode(String value) {
    mode = value;
  }

  BigDecimal coefficient;

  public BigDecimal getCoefficient() {
    return coefficient;
  }

  public void setCoefficient(BigDecimal value) {
    coefficient = value;
  }

  java.math.BigInteger ratioNumerator;

  public java.math.BigInteger getRatioNumerator() {
    return ratioNumerator;
  }

  public void setRatioNumerator(java.math.BigInteger value) {
    ratioNumerator = value;
  }

  java.math.BigInteger ratioDenominator;

  public java.math.BigInteger getRatioDenominator() {
    return ratioDenominator;
  }

  public void setRatioDenominator(java.math.BigInteger value) {
    ratioDenominator = value;
  }

  Instant observationBoundary;

  public Instant getObservationBoundary() {
    return observationBoundary;
  }

  public void setObservationBoundary(Instant value) {
    observationBoundary = value;
  }

  Instant resumeBoundary;

  public Instant getResumeBoundary() {
    return resumeBoundary;
  }

  public void setResumeBoundary(Instant value) {
    resumeBoundary = value;
  }

  boolean observationBoundaryTrusted;

  public boolean getObservationBoundaryTrusted() {
    return observationBoundaryTrusted;
  }

  public void setObservationBoundaryTrusted(boolean value) {
    observationBoundaryTrusted = value;
  }

  boolean resumeBoundaryTrusted;

  public boolean getResumeBoundaryTrusted() {
    return resumeBoundaryTrusted;
  }

  public void setResumeBoundaryTrusted(boolean value) {
    resumeBoundaryTrusted = value;
  }

  Instant automaticBoundary;

  public Instant getAutomaticBoundary() {
    return automaticBoundary;
  }

  public void setAutomaticBoundary(Instant value) {
    automaticBoundary = value;
  }

  BigDecimal permitLimit;

  public BigDecimal getPermitLimit() {
    return permitLimit;
  }

  public void setPermitLimit(BigDecimal value) {
    permitLimit = value;
  }

  Instant permitIssuedAt;

  public Instant getPermitIssuedAt() {
    return permitIssuedAt;
  }

  public void setPermitIssuedAt(Instant value) {
    permitIssuedAt = value;
  }

  UUID permitId;

  public UUID getPermitId() {
    return permitId;
  }

  public void setPermitId(UUID value) {
    permitId = value;
  }

  long permitEpoch;

  public long getPermitEpoch() {
    return permitEpoch;
  }

  public void setPermitEpoch(long value) {
    permitEpoch = value;
  }

  boolean observationActivated;

  public boolean getObservationActivated() {
    return observationActivated;
  }

  public void setObservationActivated(boolean value) {
    observationActivated = value;
  }

  UUID activeCapitalCandidateId;

  public UUID getActiveCapitalCandidateId() {
    return activeCapitalCandidateId;
  }

  public void setActiveCapitalCandidateId(UUID value) {
    activeCapitalCandidateId = value;
  }

  boolean firstAcceptance = true;

  public boolean getFirstAcceptance() {
    return firstAcceptance;
  }

  public void setFirstAcceptance(boolean value) {
    firstAcceptance = value;
  }

  boolean liveAccepted;

  public boolean getLiveAccepted() {
    return liveAccepted;
  }

  public void setLiveAccepted(boolean value) {
    liveAccepted = value;
  }

  boolean reconciled;

  public boolean getReconciled() {
    return reconciled;
  }

  public void setReconciled(boolean value) {
    reconciled = value;
  }

  boolean feedReady;

  public boolean getFeedReady() {
    return feedReady;
  }

  public void setFeedReady(boolean value) {
    feedReady = value;
  }

  String shadowVersion;

  public String getShadowVersion() {
    return shadowVersion;
  }

  public void setShadowVersion(String value) {
    shadowVersion = value;
  }

  boolean shadowBuyChecked;

  public boolean getShadowBuyChecked() {
    return shadowBuyChecked;
  }

  public void setShadowBuyChecked(boolean value) {
    shadowBuyChecked = value;
  }

  boolean shadowSellChecked;

  public boolean getShadowSellChecked() {
    return shadowSellChecked;
  }

  public void setShadowSellChecked(boolean value) {
    shadowSellChecked = value;
  }

  boolean recalculationPaused;

  public boolean getRecalculationPaused() {
    return recalculationPaused;
  }

  public void setRecalculationPaused(boolean value) {
    recalculationPaused = value;
  }

  UUID attemptId;

  public UUID getAttemptId() {
    return attemptId;
  }

  public void setAttemptId(UUID value) {
    attemptId = value;
  }

  String attemptKind;

  public String getAttemptKind() {
    return attemptKind;
  }

  public void setAttemptKind(String value) {
    attemptKind = value;
  }

  long generation;

  public long getGeneration() {
    return generation;
  }

  public void setGeneration(long value) {
    generation = value;
  }

  LocalDate completedDue;

  public LocalDate getCompletedDue() {
    return completedDue;
  }

  public void setCompletedDue(LocalDate value) {
    completedDue = value;
  }

  Instant retryAt;

  public Instant getRetryAt() {
    return retryAt;
  }

  public void setRetryAt(Instant value) {
    retryAt = value;
  }

  String lastError;

  public String getLastError() {
    return lastError;
  }

  public void setLastError(String value) {
    lastError = value;
  }

  Instant pauseStartedAt;

  public Instant getPauseStartedAt() {
    return pauseStartedAt;
  }

  public void setPauseStartedAt(Instant value) {
    pauseStartedAt = value;
  }

  UUID recalculationErrorNotificationId;

  public UUID getRecalculationErrorNotificationId() {
    return recalculationErrorNotificationId;
  }

  public void setRecalculationErrorNotificationId(UUID value) {
    recalculationErrorNotificationId = value;
  }

  Long recalculationPauseJournalBoundary;

  public Long getRecalculationPauseJournalBoundary() {
    return recalculationPauseJournalBoundary;
  }

  public void setRecalculationPauseJournalBoundary(Long value) {
    recalculationPauseJournalBoundary = value;
  }

  int failedAttempts;

  public int getFailedAttempts() {
    return failedAttempts;
  }

  public void setFailedAttempts(int value) {
    failedAttempts = value;
  }

  public ControlState() {}

  public boolean running() {
    return "SHADOW".equals(mode) || "AUTOMATIC".equals(mode);
  }

  public boolean shadowQualified(String algorithm) {
    return algorithm.equals(shadowVersion) && shadowBuyChecked && shadowSellChecked;
  }
}
