package ru.orbita.account.api.dto;

import java.util.List;

public record ExactJournalResponse(
    long id,
    java.time.Instant occurredAt,
    String category,
    String instrument,
    String detail,
    List<String> operationIds,
    List<String> orderIds,
    List<String> fillIds) {}
