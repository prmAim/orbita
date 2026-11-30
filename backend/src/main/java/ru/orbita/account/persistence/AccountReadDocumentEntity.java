package ru.orbita.account.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity(name = "AccountReadDocument")
@Table(name = "account_read_document")
@IdClass(AccountReadDocumentEntity.Key.class)
public class AccountReadDocumentEntity {
  @Id String accountId;
  @Id String kind;
  @Id String id;

  @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  String payload;

  String instrumentId;
  String ticker;
  String name;
  String side;
  String status;
  String origin;
  String state;
  boolean attention;
  Instant eventAt;

  @Column(columnDefinition = "numeric")
  BigDecimal lots;

  @Column(columnDefinition = "numeric")
  BigDecimal executedLots;

  @Column(columnDefinition = "numeric")
  BigDecimal executionPrice;

  boolean current;
  Instant observedAt;

  protected AccountReadDocumentEntity() {}

  public static class Key implements java.io.Serializable {
    public String accountId;
    public String kind;
    public String id;

    public Key() {}

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key
          && java.util.Objects.equals(accountId, key.accountId)
          && java.util.Objects.equals(kind, key.kind)
          && java.util.Objects.equals(id, key.id);
    }

    @Override
    public int hashCode() {
      return java.util.Objects.hash(accountId, kind, id);
    }
  }
}
