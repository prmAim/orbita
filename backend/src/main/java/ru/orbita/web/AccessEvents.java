package ru.orbita.web;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** LISTEN/NOTIFY conveys local command revocations to every open tab after commit. */
@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
final class AccessEvents {
  private final AccessRevocationEvents revocations;
  private final OwnerCredentials credentials;
  private final Map<SseEmitter, Long> clients = new ConcurrentHashMap<>();

  AccessEvents(AccessRevocationEvents revocations, OwnerCredentials credentials) {
    this.revocations = revocations;
    this.credentials = credentials;
  }

  @PostConstruct
  void start() {
    revocations.start(
        new AccessRevocationEvents.Observer() {
          @Override
          public void revoked(long generation) {
            clients.forEach(
                (emitter, original) -> {
                  if (original != generation) revoke(emitter);
                });
          }

          @Override
          public void heartbeat() {
            sendHeartbeat();
          }

          @Override
          public void disconnected() {
            clients.forEach(
                (emitter, generation) ->
                    emitter.completeWithError(new IOException("Канал доступа закрыт")));
            clients.clear();
          }
        });
  }

  @GetMapping(value = "/api/access-events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter events(@AuthenticationPrincipal OwnerCredentials.Owner owner)
      throws IOException, InterruptedException {
    if (owner == null || !revocations.awaitReady(5, TimeUnit.SECONDS))
      throw new IllegalStateException("Канал доступа недоступен");
    var emitter = new SseEmitter(0L);
    clients.put(emitter, owner.generation());
    emitter.onCompletion(() -> clients.remove(emitter));
    emitter.onTimeout(() -> clients.remove(emitter));
    emitter.onError(error -> clients.remove(emitter));
    if (owner.generation() != credentials.generation()) revoke(emitter);
    else emitter.send(SseEmitter.event().name("ready").data("connected"));
    return emitter;
  }

  private void sendHeartbeat() {
    clients.forEach(
        (emitter, generation) -> {
          try {
            emitter.send(SseEmitter.event().comment("access connection alive"));
          } catch (IOException | RuntimeException failure) {
            clients.remove(emitter);
            emitter.completeWithError(failure);
          }
        });
  }

  private void revoke(SseEmitter emitter) {
    try {
      emitter.send(SseEmitter.event().name("access-revoked").data("locked"));
      emitter.complete();
    } catch (IOException | RuntimeException failure) {
      emitter.completeWithError(failure);
    } finally {
      clients.remove(emitter);
    }
  }

  @PreDestroy
  void close() {
    revocations.close();
    clients.forEach((emitter, generation) -> emitter.complete());
    clients.clear();
  }
}
