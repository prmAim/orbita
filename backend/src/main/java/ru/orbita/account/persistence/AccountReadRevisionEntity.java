package ru.orbita.account.persistence;

import jakarta.persistence.*;

@Entity(name = "AccountReadRevision")
@Table(name = "account_read_revision")
public class AccountReadRevisionEntity {
  @Id String accountId;
  String localRevision;

  protected AccountReadRevisionEntity() {}
}
