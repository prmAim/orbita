package ru.orbita.account.api;

import java.util.Map;
import org.springframework.stereotype.Component;
import ru.orbita.account.AccountReadService;
import ru.orbita.account.api.dto.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public final class AccountResponseMapper {
  private final JsonMapper json;

  public AccountResponseMapper(JsonMapper json) {
    // Fail on unmodelled projection fields rather than silently lose wire data.
    this.json =
        json.rebuild()
            .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
  }

  public <T> AccountPageResponse<T> page(AccountReadService.Page value, Class<T> itemType) {
    return new AccountPageResponse<>(
        value.items().stream().map(row -> response(row, itemType)).toList(),
        value.total(),
        value.page(),
        value.size(),
        value.sort(),
        value.direction(),
        json.convertValue(
            value.freshness(), new TypeReference<Map<String, FreshnessResponse>>() {}),
        value.cash().stream().map(row -> response(row, CashResponse.class)).toList());
  }

  /**
   * Bridge from the existing persisted read model; amounts and ISO strings are not recalculated.
   */
  public <T> T response(Map<String, Object> value, Class<T> type) {
    return json.convertValue(value, type);
  }
}
