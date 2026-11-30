package ru.orbita.web;

import java.util.concurrent.TimeUnit;

/** Transport-independent stream of committed credential revocations. */
public interface AccessRevocationEvents {
  interface Observer {
    void revoked(long generation);

    void heartbeat();

    void disconnected();
  }

  void start(Observer observer);

  boolean awaitReady(long timeout, TimeUnit unit) throws InterruptedException;

  void close();
}
