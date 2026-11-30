package ru.orbita.web.persistence;

import jakarta.persistence.*;
import java.sql.Timestamp;

/** Persistence-only singleton; generation is the session revocation counter, not an ORM version. */
@Entity(name = "OwnerCredential")
@Table(name = "owner_credential")
public class OwnerCredentialEntity {
  @Id boolean singleton;

  @Column(name = "password_hash", columnDefinition = "text")
  String passwordHash;

  @Column(nullable = false)
  long generation;

  @Column(name = "changed_at", nullable = false, columnDefinition = "timestamptz")
  Timestamp changedAt;
}
