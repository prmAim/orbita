package ru.orbita.operations.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import ru.orbita.operations.MigrationRepository.VerificationRecord;

@Entity(name = "MigrationVerification")
@Table(name = "migration_verification")
public class MigrationVerificationEntity {
  @Id UUID id;
  Instant checkedAt;
  String manifestHash;
  String executionId;
  boolean journalMatches;
  boolean settingsMatch;
  boolean executionMatches;
  boolean calculationMatches;

  @Column(columnDefinition = "text")
  String detail;

  protected MigrationVerificationEntity() {}

  MigrationVerificationEntity(String executionId, VerificationRecord proof) {
    this.id = proof.id();
    this.checkedAt = proof.checkedAt();
    this.manifestHash = proof.manifestHash();
    this.executionId = executionId;
    this.journalMatches = proof.journalMatches();
    this.settingsMatch = proof.settingsMatches();
    this.executionMatches = proof.executionMatches();
    this.calculationMatches = proof.calculationMatches();
    this.detail = proof.detail();
  }
}
