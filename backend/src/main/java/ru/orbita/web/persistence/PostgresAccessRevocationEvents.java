package ru.orbita.web.persistence;

import java.sql.Connection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;
import ru.orbita.web.AccessRevocationEvents;

/** A dedicated connection is required because LISTEN is PostgreSQL session state. */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public final class PostgresAccessRevocationEvents implements AccessRevocationEvents {
  private final DataSource datasource;
  private final AtomicBoolean running = new AtomicBoolean();
  private final CountDownLatch ready = new CountDownLatch(1);
  private volatile Connection connection;
  private Thread listener;

  public PostgresAccessRevocationEvents(DataSource datasource) {
    this.datasource = datasource;
  }

  @Override
  public void start(Observer observer) {
    if (!running.compareAndSet(false, true))
      throw new IllegalStateException("Listener already started");
    listener = Thread.ofVirtual().name("orbita-access-revocation").start(() -> listen(observer));
  }

  @Override
  public boolean awaitReady(long timeout, TimeUnit unit) throws InterruptedException {
    return ready.await(timeout, unit);
  }

  private void listen(Observer observer) {
    while (running.get()) {
      try (Connection current = datasource.getConnection()) {
        connection = current;
        try (var statement = current.createStatement()) {
          statement.execute("LISTEN orbita_access_changed");
        }
        ready.countDown();
        PGConnection postgres = current.unwrap(PGConnection.class);
        long heartbeat = System.nanoTime();
        while (running.get()) {
          var notifications = postgres.getNotifications(1000);
          if (notifications != null)
            for (var notification : notifications)
              observer.revoked(Long.parseLong(notification.getParameter()));
          if (System.nanoTime() - heartbeat >= TimeUnit.SECONDS.toNanos(10)) {
            heartbeat = System.nanoTime();
            observer.heartbeat();
          }
        }
      } catch (Exception failure) {
        observer.disconnected();
        if (running.get())
          try {
            Thread.sleep(1000);
          } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
          }
      } finally {
        connection = null;
      }
    }
  }

  @Override
  public void close() {
    running.set(false);
    if (listener != null) listener.interrupt();
    var current = connection;
    if (current != null)
      try {
        current.close();
      } catch (java.sql.SQLException ignored) {
      }
  }
}
