package ru.orbita.copy.persistence;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.Objects;
import ru.orbita.copy.SourceExecutionAliasId;

@Embeddable
@Access(AccessType.FIELD)
public class SourceExecutionAliasKey implements Serializable {
  @Column(name = "account_id", nullable = false)
  private String accountId;

  @Column(name = "alias_trade_id", nullable = false)
  private String aliasTradeId;

  public SourceExecutionAliasKey() {}

  public SourceExecutionAliasKey(SourceExecutionAliasId id) {
    accountId = id.getAccountId();
    aliasTradeId = id.getAliasTradeId();
  }

  public SourceExecutionAliasId domain() {
    return new SourceExecutionAliasId(accountId, aliasTradeId);
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) return true;
    return other instanceof SourceExecutionAliasKey that
        && Objects.equals(accountId, that.accountId)
        && Objects.equals(aliasTradeId, that.aliasTradeId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(accountId, aliasTradeId);
  }
}
