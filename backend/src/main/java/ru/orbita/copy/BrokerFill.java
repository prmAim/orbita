package ru.orbita.copy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class BrokerFill {
  String id;

  UUID intentId;

  String tradeId;

  BigDecimal lots;

  BigDecimal price;

  String currency;

  Instant executedAt;

  public BrokerFill() {}

  public String getId() {
    return id;
  }

  public void setId(String value) {
    id = value;
  }

  public UUID getIntentId() {
    return intentId;
  }

  public void setIntentId(UUID value) {
    intentId = value;
  }

  public String getTradeId() {
    return tradeId;
  }

  public void setTradeId(String value) {
    tradeId = value;
  }

  public BigDecimal getLots() {
    return lots;
  }

  public void setLots(BigDecimal value) {
    lots = value;
  }

  public BigDecimal getPrice() {
    return price;
  }

  public void setPrice(BigDecimal value) {
    price = value;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String value) {
    currency = value;
  }

  public Instant getExecutedAt() {
    return executedAt;
  }

  public void setExecutedAt(Instant value) {
    executedAt = value;
  }
}
