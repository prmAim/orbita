package ru.orbita.web;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import ru.orbita.operations.MigrationService;
import ru.orbita.operations.api.dto.*;

@RestController
@RequestMapping("/api/migration")
final class MigrationController {
  private final MigrationService migration;

  MigrationController(MigrationService migration) {
    this.migration = migration;
  }

  @PostMapping("/manifest")
  ManifestResponse export(@Valid @RequestBody ExportManifestRequest request) {
    return ManifestResponse.from(migration.exportManifest(request.executionId()));
  }

  @PostMapping("/verify")
  MigrationVerificationResponse compare(@RequestBody VerifyManifestRequest manifest) {
    return MigrationVerificationResponse.from(migration.compare(manifest.toManifest()));
  }

  @GetMapping("/verifications")
  List<MigrationVerificationResponse> list() {
    return migration.verifications().stream().map(MigrationVerificationResponse::from).toList();
  }
}
