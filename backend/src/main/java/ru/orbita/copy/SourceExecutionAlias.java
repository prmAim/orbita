package ru.orbita.copy;

public class SourceExecutionAlias {
  SourceExecutionAliasId id;

  String executionTradeId;

  String canonicalTradeId;

  String fingerprint;

  public SourceExecutionAlias() {}

  SourceExecutionAlias(
      String accountId,
      String aliasTradeId,
      String executionTradeId,
      String canonicalTradeId,
      String fingerprint) {
    this.id = new SourceExecutionAliasId(accountId, aliasTradeId);
    this.executionTradeId = executionTradeId;
    this.canonicalTradeId = canonicalTradeId;
    this.fingerprint = fingerprint;
  }

  public SourceExecutionAliasId getId() {
    return id;
  }

  public void setId(SourceExecutionAliasId value) {
    id = value;
  }

  public String getExecutionTradeId() {
    return executionTradeId;
  }

  public void setExecutionTradeId(String value) {
    executionTradeId = value;
  }

  public String getCanonicalTradeId() {
    return canonicalTradeId;
  }

  public void setCanonicalTradeId(String value) {
    canonicalTradeId = value;
  }

  public String getFingerprint() {
    return fingerprint;
  }

  public void setFingerprint(String value) {
    fingerprint = value;
  }
}
