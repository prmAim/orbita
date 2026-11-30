package ru.orbita.copy;

import java.math.BigDecimal;
import java.time.Instant;

/** Domain state without ORM dependencies; repository-owned instances stay in their transaction. */
public class SourceExecutionState {
  String id;
  String accountId;
  String tradeId;
  String sourceOrderId;
  String instrumentId;
  String side;
  BigDecimal lots;
  BigDecimal price;
  String currency;
  Instant executedAt;
  Instant receivedAt;
  BigDecimal coefficient;
  java.math.BigInteger ratioNumerator;
  java.math.BigInteger ratioDenominator;
  BigDecimal contribution;
  String disposition = "RECEIVED";
  long newLots;
  boolean requiresRecovery;
  long acceptedSequence;
  long receivedSequence;

  public String getId() {
    return id;
  }

  public void setId(String value) {
    id = value;
  }

  public String getAccountId() {
    return accountId;
  }

  public void setAccountId(String value) {
    accountId = value;
  }

  public String getTradeId() {
    return tradeId;
  }

  public void setTradeId(String value) {
    tradeId = value;
  }

  public String getSourceOrderId() {
    return sourceOrderId;
  }

  public void setSourceOrderId(String value) {
    sourceOrderId = value;
  }

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  public String getSide() {
    return side;
  }

  public void setSide(String value) {
    side = value;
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

  public Instant getReceivedAt() {
    return receivedAt;
  }

  public void setReceivedAt(Instant value) {
    receivedAt = value;
  }

  public BigDecimal getCoefficient() {
    return coefficient;
  }

  public void setCoefficient(BigDecimal value) {
    coefficient = value;
  }

  public java.math.BigInteger getRatioNumerator() {
    return ratioNumerator;
  }

  public void setRatioNumerator(java.math.BigInteger value) {
    ratioNumerator = value;
  }

  public java.math.BigInteger getRatioDenominator() {
    return ratioDenominator;
  }

  public void setRatioDenominator(java.math.BigInteger value) {
    ratioDenominator = value;
  }

  public BigDecimal getContribution() {
    return contribution;
  }

  public void setContribution(BigDecimal value) {
    contribution = value;
  }

  public String getDisposition() {
    return disposition;
  }

  public void setDisposition(String value) {
    disposition = value;
  }

  public long getNewLots() {
    return newLots;
  }

  public void setNewLots(long value) {
    newLots = value;
  }

  public boolean getRequiresRecovery() {
    return requiresRecovery;
  }

  public void setRequiresRecovery(boolean value) {
    requiresRecovery = value;
  }

  public long getAcceptedSequence() {
    return acceptedSequence;
  }

  public void setAcceptedSequence(long value) {
    acceptedSequence = value;
  }

  public long getReceivedSequence() {
    return receivedSequence;
  }

  public void setReceivedSequence(long value) {
    receivedSequence = value;
  }

  public SourceExecutionState() {}
}
