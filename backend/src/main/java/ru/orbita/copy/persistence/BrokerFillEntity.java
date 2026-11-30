package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.copy.BrokerFill;

/** Property access preserves identity and dirty checking in the caller transaction. */
@Entity(name = "BrokerFillEntity")
@Table(
    name = "broker_fill",
    uniqueConstraints = @UniqueConstraint(columnNames = {"intent_id", "trade_id"}))
public class BrokerFillEntity {
  private final BrokerFill state;

  protected BrokerFillEntity() {
    state = new BrokerFill();
  }

  public BrokerFillEntity(BrokerFill state) {
    this.state = java.util.Objects.requireNonNull(state);
  }

  @Transient
  public BrokerFill state() {
    return state;
  }

  public static BrokerFill domain(BrokerFillEntity row) {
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
  public UUID getIntentId() {
    return state.getIntentId();
  }

  public void setIntentId(UUID value) {
    state.setIntentId(value);
  }

  @Column(nullable = false)
  public String getTradeId() {
    return state.getTradeId();
  }

  public void setTradeId(String value) {
    state.setTradeId(value);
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

  @Column(nullable = false)
  public Instant getExecutedAt() {
    return state.getExecutedAt();
  }

  public void setExecutedAt(Instant value) {
    state.setExecutedAt(value);
  }
}
