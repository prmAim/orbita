package ru.orbita.web;

import java.util.List;

/** Data access participating in the application service transaction. */
public interface OwnerCredentialRepository {
  List<Credential> findConfigured();

  long generation();

  void lock();

  void replace(String hash);

  /** Enqueues the generation signal in the same transaction as the credential mutation. */
  void notifyRevocation(long generation);

  record Credential(String hash, long generation) {
    @Override
    public String toString() {
      return "Credential[generation=" + generation + "]";
    }
  }
}
