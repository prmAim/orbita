package ru.orbita.account.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity(name = "AccountReadFreshness")
@Table(name = "account_read_freshness")
@IdClass(AccountReadFreshnessEntity.Key.class)
public class AccountReadFreshnessEntity {
  @Id String accountId;
  @Id String section;
  String status;
  Instant lastAttemptAt;
  Instant lastSuccessAt;
  Instant fromInclusive;
  Instant throughInclusive;
  boolean complete;

  @Column(columnDefinition = "text")
  String detail;

  protected AccountReadFreshnessEntity() {}

  public static class Key implements java.io.Serializable {
    public String accountId;
    public String section;

    public Key() {}

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key
          && java.util.Objects.equals(accountId, key.accountId)
          && java.util.Objects.equals(section, key.section);
    }

    @Override
    public int hashCode() {
      return java.util.Objects.hash(accountId, section);
    }
  }
}
