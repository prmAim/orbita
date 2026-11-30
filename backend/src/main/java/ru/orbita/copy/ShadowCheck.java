package ru.orbita.copy;

import java.time.Instant;
import java.util.UUID;

public class ShadowCheck {
  UUID id;

  String executionId;

  String algorithmVersion;

  String side;

  Instant checkedAt;

  boolean executionMatches;
  boolean calculationMatches;

  String detail;

  String independentHistory;

  java.math.BigDecimal replayContribution;

  Long replayNewLots;

  public ShadowCheck() {}

  public record View(
      UUID id,
      String executionId,
      String algorithmVersion,
      String side,
      Instant checkedAt,
      boolean executionMatches,
      boolean calculationMatches,
      String detail,
      java.math.BigDecimal replayContribution,
      Long replayNewLots) {}

  public View view() {
    return new View(
        id,
        executionId,
        algorithmVersion,
        side,
        checkedAt,
        executionMatches,
        calculationMatches,
        detail,
        replayContribution,
        replayNewLots);
  }

  public UUID getId() {
    return id;
  }

  public void setId(UUID value) {
    id = value;
  }

  public String getExecutionId() {
    return executionId;
  }

  public void setExecutionId(String value) {
    executionId = value;
  }

  public String getAlgorithmVersion() {
    return algorithmVersion;
  }

  public void setAlgorithmVersion(String value) {
    algorithmVersion = value;
  }

  public String getSide() {
    return side;
  }

  public void setSide(String value) {
    side = value;
  }

  public Instant getCheckedAt() {
    return checkedAt;
  }

  public void setCheckedAt(Instant value) {
    checkedAt = value;
  }

  public boolean getExecutionMatches() {
    return executionMatches;
  }

  public void setExecutionMatches(boolean value) {
    executionMatches = value;
  }

  public boolean getCalculationMatches() {
    return calculationMatches;
  }

  public void setCalculationMatches(boolean value) {
    calculationMatches = value;
  }

  public String getDetail() {
    return detail;
  }

  public void setDetail(String value) {
    detail = value;
  }

  public String getIndependentHistory() {
    return independentHistory;
  }

  public void setIndependentHistory(String value) {
    independentHistory = value;
  }

  public java.math.BigDecimal getReplayContribution() {
    return replayContribution;
  }

  public void setReplayContribution(java.math.BigDecimal value) {
    replayContribution = value;
  }

  public Long getReplayNewLots() {
    return replayNewLots;
  }

  public void setReplayNewLots(Long value) {
    replayNewLots = value;
  }
}
