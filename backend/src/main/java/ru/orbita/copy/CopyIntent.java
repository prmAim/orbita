package ru.orbita.copy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Domain state without ORM dependencies; repository-owned instances stay in their transaction. */
public class CopyIntent {
  UUID id;
  String executionId;
  String instrumentId;
  String sourceOrderId;
  String side;
  String currency;
  long lots;
  BigDecimal referencePrice;
  Instant executedAt;
  Instant createdAt;
  String status = "WAITING";
  BigDecimal limitPrice;
  BigDecimal reservedMoney = BigDecimal.ZERO;
  BigDecimal commissionReserve = BigDecimal.ZERO;
  BigDecimal buyPrincipalPerLot;
  long reservedLots;
  long executedLots;
  long skippedLots;
  String brokerOrderId;
  Instant sentAt;
  Instant deadline;
  boolean deadlineReliable;
  String reason;
  boolean fullClose;
  String recoveryFirstBuy;
  String recoverySecondBuy;
  long recoveryFirstTarget;
  long recoverySecondTarget;
  boolean acceptanceAttempt;
  boolean acceptanceOrderReconciled;
  boolean acceptanceReconciled;
  long requestedLots;
  long prioritySequence;
  boolean cancellationPending;
  java.util.UUID unknownNotification;
  BigDecimal permittedRubLimit;
  BigDecimal firstBestOpposite;
  UUID retryOf;
  UUID consumedPermitId;
  long consumedPermitEpoch;
  long controlGeneration;
  Instant permittedIssuedAt;
  BigDecimal actualCommission;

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

  public String getInstrumentId() {
    return instrumentId;
  }

  public void setInstrumentId(String value) {
    instrumentId = value;
  }

  public String getSourceOrderId() {
    return sourceOrderId;
  }

  public void setSourceOrderId(String value) {
    sourceOrderId = value;
  }

  public String getSide() {
    return side;
  }

  public void setSide(String value) {
    side = value;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String value) {
    currency = value;
  }

  public long getLots() {
    return lots;
  }

  public void setLots(long value) {
    lots = value;
  }

  public BigDecimal getReferencePrice() {
    return referencePrice;
  }

  public void setReferencePrice(BigDecimal value) {
    referencePrice = value;
  }

  public Instant getExecutedAt() {
    return executedAt;
  }

  public void setExecutedAt(Instant value) {
    executedAt = value;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant value) {
    createdAt = value;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String value) {
    status = value;
  }

  public BigDecimal getLimitPrice() {
    return limitPrice;
  }

  public void setLimitPrice(BigDecimal value) {
    limitPrice = value;
  }

  public BigDecimal getReservedMoney() {
    return reservedMoney;
  }

  public void setReservedMoney(BigDecimal value) {
    reservedMoney = value;
  }

  public BigDecimal getCommissionReserve() {
    return commissionReserve;
  }

  public void setCommissionReserve(BigDecimal value) {
    commissionReserve = value;
  }

  public BigDecimal getBuyPrincipalPerLot() {
    return buyPrincipalPerLot;
  }

  public void setBuyPrincipalPerLot(BigDecimal value) {
    buyPrincipalPerLot = value;
  }

  public long getReservedLots() {
    return reservedLots;
  }

  public void setReservedLots(long value) {
    reservedLots = value;
  }

  public long getExecutedLots() {
    return executedLots;
  }

  public void setExecutedLots(long value) {
    executedLots = value;
  }

  public long getSkippedLots() {
    return skippedLots;
  }

  public void setSkippedLots(long value) {
    skippedLots = value;
  }

  public String getBrokerOrderId() {
    return brokerOrderId;
  }

  public void setBrokerOrderId(String value) {
    brokerOrderId = value;
  }

  public Instant getSentAt() {
    return sentAt;
  }

  public void setSentAt(Instant value) {
    sentAt = value;
  }

  public Instant getDeadline() {
    return deadline;
  }

  public void setDeadline(Instant value) {
    deadline = value;
  }

  public boolean getDeadlineReliable() {
    return deadlineReliable;
  }

  public void setDeadlineReliable(boolean value) {
    deadlineReliable = value;
  }

  public String getReason() {
    return reason;
  }

  public void setReason(String value) {
    reason = value;
  }

  public boolean getFullClose() {
    return fullClose;
  }

  public void setFullClose(boolean value) {
    fullClose = value;
  }

  public String getRecoveryFirstBuy() {
    return recoveryFirstBuy;
  }

  public void setRecoveryFirstBuy(String value) {
    recoveryFirstBuy = value;
  }

  public String getRecoverySecondBuy() {
    return recoverySecondBuy;
  }

  public void setRecoverySecondBuy(String value) {
    recoverySecondBuy = value;
  }

  public long getRecoveryFirstTarget() {
    return recoveryFirstTarget;
  }

  public void setRecoveryFirstTarget(long value) {
    recoveryFirstTarget = value;
  }

  public long getRecoverySecondTarget() {
    return recoverySecondTarget;
  }

  public void setRecoverySecondTarget(long value) {
    recoverySecondTarget = value;
  }

  public boolean getAcceptanceAttempt() {
    return acceptanceAttempt;
  }

  public void setAcceptanceAttempt(boolean value) {
    acceptanceAttempt = value;
  }

  public boolean getAcceptanceOrderReconciled() {
    return acceptanceOrderReconciled;
  }

  public void setAcceptanceOrderReconciled(boolean value) {
    acceptanceOrderReconciled = value;
  }

  public boolean getAcceptanceReconciled() {
    return acceptanceReconciled;
  }

  public void setAcceptanceReconciled(boolean value) {
    acceptanceReconciled = value;
  }

  public long getRequestedLots() {
    return requestedLots;
  }

  public void setRequestedLots(long value) {
    requestedLots = value;
  }

  public long getPrioritySequence() {
    return prioritySequence;
  }

  public void setPrioritySequence(long value) {
    prioritySequence = value;
  }

  public boolean getCancellationPending() {
    return cancellationPending;
  }

  public void setCancellationPending(boolean value) {
    cancellationPending = value;
  }

  public java.util.UUID getUnknownNotification() {
    return unknownNotification;
  }

  public void setUnknownNotification(java.util.UUID value) {
    unknownNotification = value;
  }

  public BigDecimal getPermittedRubLimit() {
    return permittedRubLimit;
  }

  public void setPermittedRubLimit(BigDecimal value) {
    permittedRubLimit = value;
  }

  public BigDecimal getFirstBestOpposite() {
    return firstBestOpposite;
  }

  public void setFirstBestOpposite(BigDecimal value) {
    firstBestOpposite = value;
  }

  public UUID getRetryOf() {
    return retryOf;
  }

  public void setRetryOf(UUID value) {
    retryOf = value;
  }

  public UUID getConsumedPermitId() {
    return consumedPermitId;
  }

  public void setConsumedPermitId(UUID value) {
    consumedPermitId = value;
  }

  public long getConsumedPermitEpoch() {
    return consumedPermitEpoch;
  }

  public void setConsumedPermitEpoch(long value) {
    consumedPermitEpoch = value;
  }

  public long getControlGeneration() {
    return controlGeneration;
  }

  public void setControlGeneration(long value) {
    controlGeneration = value;
  }

  public Instant getPermittedIssuedAt() {
    return permittedIssuedAt;
  }

  public void setPermittedIssuedAt(Instant value) {
    permittedIssuedAt = value;
  }

  public BigDecimal getActualCommission() {
    return actualCommission;
  }

  public void setActualCommission(BigDecimal value) {
    actualCommission = value;
  }

  public CopyIntent() {}

  BigDecimal originalBuyPrincipalPerLot() {
    if (buyPrincipalPerLot != null) return buyPrincipalPerLot;
    // Through V20, active BUY orders held the entire original principal plus fees.
    if (requestedLots <= 0
        || limitPrice == null
        || limitPrice.signum() <= 0
        || commissionReserve == null
        || commissionReserve.signum() < 0
        || reservedMoney == null) return null;
    try {
      var principal = reservedMoney.subtract(commissionReserve);
      int lotSize =
          principal.divide(limitPrice.multiply(BigDecimal.valueOf(requestedLots))).intValueExact();
      return lotSize > 0 ? limitPrice.multiply(BigDecimal.valueOf(lotSize)) : null;
    } catch (ArithmeticException unproven) {
      return null;
    }
  }

  void reserveRemainingBuyPrincipal() {
    if (!"BUY".equals(side) || executedLots <= 0 || executedLots >= requestedLots) return;
    buyPrincipalPerLot = originalBuyPrincipalPerLot();
    if (buyPrincipalPerLot == null) return;
    var remaining = BigDecimal.valueOf(requestedLots - executedLots);
    reservedMoney = buyPrincipalPerLot.multiply(remaining).add(commissionReserve);
  }

  record Execution(
      String id,
      String instrumentId,
      String sourceOrderId,
      String side,
      String currency,
      BigDecimal price,
      Instant executedAt,
      long receivedSequence) {}

  static CopyIntent fromExecution(Execution event, long lots, Instant now) {
    if (lots <= 0) throw new IllegalArgumentException("An intent requires positive lots");
    var intent = new CopyIntent();
    intent.id = UUID.randomUUID();
    intent.executionId = event.id;
    intent.instrumentId = event.instrumentId;
    intent.sourceOrderId = event.sourceOrderId;
    intent.side = event.side;
    intent.currency = event.currency;
    intent.lots = lots;
    intent.referencePrice = event.price;
    intent.executedAt = event.executedAt;
    intent.createdAt = now;
    intent.prioritySequence = event.receivedSequence;
    return intent;
  }

  public record View(
      UUID id,
      String instrumentId,
      String sourceOrderId,
      String side,
      String currency,
      long lots,
      long executedLots,
      long skippedLots,
      String status,
      BigDecimal limitPrice,
      BigDecimal reservedMoney,
      Instant deadline,
      String reason,
      boolean deadlineReliable) {}

  public View view() {
    return new View(
        id,
        instrumentId,
        sourceOrderId,
        side,
        currency,
        lots,
        executedLots,
        skippedLots,
        status,
        limitPrice,
        reservedMoney,
        deadline,
        reason,
        deadlineReliable);
  }
}
