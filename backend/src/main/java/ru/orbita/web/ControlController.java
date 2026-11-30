package ru.orbita.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import ru.orbita.control.ControlService;
import ru.orbita.control.api.dto.*;
import ru.orbita.copy.AcceptanceService;
import ru.orbita.copy.CopyService;
import ru.orbita.copy.api.dto.*;
import ru.orbita.journal.api.dto.JournalResponse;

@RestController
@RequestMapping("/api")
final class ControlController {
  private final ControlService control;
  private final AcceptanceService acceptance;
  private final CopyService copies;

  ControlController(ControlService control, AcceptanceService acceptance, CopyService copies) {
    this.control = control;
    this.acceptance = acceptance;
    this.copies = copies;
  }

  @GetMapping("/positions")
  List<PositionResponse> positions() {
    return copies.positions().stream()
        .map(
            row ->
                new PositionResponse(
                    row.instrumentId(),
                    row.copiedLots(),
                    row.manualLots(),
                    StatusResponse.decimal(row.brokerLots()),
                    row.brokerReadAt(),
                    row.brokerInventoryQualified()))
        .toList();
  }

  @GetMapping("/acceptance/checks")
  List<ShadowCheckResponse> acceptance() {
    return acceptance.checks().stream().map(ShadowCheckResponse::from).toList();
  }

  @GetMapping("/status")
  StatusResponse status() {
    return StatusResponse.from(control.status());
  }

  @GetMapping("/instruments")
  List<InstrumentResponse> instruments() {
    return control.instruments().stream().map(InstrumentResponse::from).toList();
  }

  @GetMapping("/journal")
  List<JournalResponse> journal(
      @RequestParam(defaultValue = "0") long before,
      @RequestParam(defaultValue = "100") int limit) {
    return copies.journal(before, limit).stream().map(JournalResponse::from).toList();
  }

  @PostMapping("/control/start")
  StatusResponse start() {
    return StatusResponse.from(control.start());
  }

  @PostMapping("/control/stop")
  StatusResponse stop() {
    return StatusResponse.from(control.stop());
  }

  @PostMapping("/control/recalculate")
  StatusResponse recalculate() {
    return StatusResponse.from(control.recalculate());
  }

  @PostMapping("/control/permit")
  StatusResponse permit(@Valid @RequestBody PermitRequest request) {
    return StatusResponse.from(control.issuePermit(request.rubLimit()));
  }

  @PostMapping("/control/revoke-permit")
  StatusResponse revoke() {
    return StatusResponse.from(control.revokePermit());
  }

  @PostMapping("/control/automatic")
  StatusResponse automatic() {
    return StatusResponse.from(control.enableAutomatic());
  }

  @PostMapping("/instruments/{id}/pause")
  void pause(
      @PathVariable @Size(max = 200) String id, @Valid @RequestBody PauseInstrumentRequest reason) {
    control.pauseInstrument(id, reason.text());
  }

  @PostMapping("/instruments/{id}/resume")
  void resume(@PathVariable @Size(max = 200) String id) {
    control.resumeInstrument(id);
  }
}
