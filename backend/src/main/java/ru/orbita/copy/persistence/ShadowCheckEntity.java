package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.copy.ShadowCheck;

/** Property access preserves identity and dirty checking in the caller transaction. */
@Entity(name = "ShadowCheck")
@Table(name = "shadow_check")
public class ShadowCheckEntity {
  private final ShadowCheck state;

  protected ShadowCheckEntity() {
    state = new ShadowCheck();
  }

  public ShadowCheckEntity(ShadowCheck state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public ShadowCheck state() {
    return state;
  }

  public static ShadowCheck domain(ShadowCheckEntity row) {
    return row == null ? null : row.state();
  }

  @Id
  public UUID getId() {
    return state.getId();
  }

  public void setId(UUID value) {
    state.setId(value);
  }

  @Column(nullable = false)
  public String getExecutionId() {
    return state.getExecutionId();
  }

  public void setExecutionId(String value) {
    state.setExecutionId(value);
  }

  @Column(nullable = false)
  public String getAlgorithmVersion() {
    return state.getAlgorithmVersion();
  }

  public void setAlgorithmVersion(String value) {
    state.setAlgorithmVersion(value);
  }

  @Column(nullable = false)
  public String getSide() {
    return state.getSide();
  }

  public void setSide(String value) {
    state.setSide(value);
  }

  @Column(nullable = false)
  public Instant getCheckedAt() {
    return state.getCheckedAt();
  }

  public void setCheckedAt(Instant value) {
    state.setCheckedAt(value);
  }

  public boolean getExecutionMatches() {
    return state.getExecutionMatches();
  }

  public void setExecutionMatches(boolean value) {
    state.setExecutionMatches(value);
  }

  public boolean getCalculationMatches() {
    return state.getCalculationMatches();
  }

  public void setCalculationMatches(boolean value) {
    state.setCalculationMatches(value);
  }

  @Column(nullable = false, columnDefinition = "text")
  public String getDetail() {
    return state.getDetail();
  }

  public void setDetail(String value) {
    state.setDetail(value);
  }

  @Column(columnDefinition = "text")
  public String getIndependentHistory() {
    return state.getIndependentHistory();
  }

  public void setIndependentHistory(String value) {
    state.setIndependentHistory(value);
  }

  @Column(precision = 150, scale = 100)
  public java.math.BigDecimal getReplayContribution() {
    return state.getReplayContribution();
  }

  public void setReplayContribution(java.math.BigDecimal value) {
    state.setReplayContribution(value);
  }

  public Long getReplayNewLots() {
    return state.getReplayNewLots();
  }

  public void setReplayNewLots(Long value) {
    state.setReplayNewLots(value);
  }
}
