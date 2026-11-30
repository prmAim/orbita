package ru.orbita.copy;

import java.io.Serializable;
import java.util.Objects;

public class SourceExecutionAliasId implements Serializable {
  String accountId;

  String aliasTradeId;

  protected SourceExecutionAliasId() {}

  public SourceExecutionAliasId(String accountId, String aliasTradeId) {
    this.accountId = accountId;
    this.aliasTradeId = aliasTradeId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) return true;
    if (!(other instanceof SourceExecutionAliasId that)) return false;
    return Objects.equals(accountId, that.accountId)
        && Objects.equals(aliasTradeId, that.aliasTradeId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(accountId, aliasTradeId);
  }

  public String getAccountId() {
    return accountId;
  }

  public String getAliasTradeId() {
    return aliasTradeId;
  }
}
