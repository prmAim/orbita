package ru.orbita.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import ru.orbita.control.OrbitaProperties;
import ru.orbita.copy.AcceptanceService;

class MigrationJournalFingerprintTest {
  @Test
  void journalFingerprintKeepsTheExistingFramingOrderNullAndUtf8Encoding() {
    var repository = mock(MigrationRepository.class);
    var manager = mock(PlatformTransactionManager.class);
    when(manager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
    var at = Instant.parse("2026-11-28T12:00:00.123456Z");
    var instrument = new AtomicReference<String>();
    doAnswer(
            call -> {
              Consumer<MigrationRepository.JournalEntry> visitor = call.getArgument(1);
              visitor.accept(
                  new MigrationRepository.JournalEntry(
                      7, at, "EVENT", instrument.get(), "Юникод + | :"));
              return null;
            })
        .when(repository)
        .visitJournal(eq(7L), any());
    var service =
        new MigrationService(
            repository,
            mock(AcceptanceService.class),
            new OrbitaProperties("source", "mirror", 0L, false, true, false),
            Clock.fixed(at, ZoneOffset.UTC),
            manager);
    // SHA-256 of the pre-extraction protocol: null marker or UTF-8 with a 4-byte length.
    var manifest =
        new MigrationService.Manifest(
            1,
            "execution",
            "a".repeat(64),
            7,
            "46432366b387154df94887358a89d07e5c954fba81ebbc58e78baeae419dd4c1",
            "b".repeat(64),
            "c".repeat(64),
            "d".repeat(64),
            at);
    assertThat(service.compare(manifest).journalMatches()).isTrue();
    instrument.set("");
    assertThat(service.compare(manifest).journalMatches()).isFalse();
    verify(repository, times(2)).saveVerification(eq("execution"), any());
  }
}
