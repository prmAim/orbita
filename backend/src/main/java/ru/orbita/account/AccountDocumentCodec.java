package ru.orbita.account;

import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Conversion of the existing JSON read model without losing decimal precision. */
@Component
public final class AccountDocumentCodec {
  private final JsonMapper json;

  public AccountDocumentCodec(JsonMapper json) {
    this.json =
        json.rebuild()
            .enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
  }

  public Map<String, Object> decode(String value) {
    return json.readValue(value, new TypeReference<LinkedHashMap<String, Object>>() {});
  }

  public <T> T convert(Map<String, Object> value, Class<T> type) {
    return json.convertValue(value, type);
  }

  public Map<String, Object> map(Object value) {
    return json.convertValue(value, new TypeReference<LinkedHashMap<String, Object>>() {});
  }

  public String encode(Object value) {
    return json.writeValueAsString(value);
  }

  public static LinkedHashMap<String, Object> fields(Object... pairs) {
    var result = new LinkedHashMap<String, Object>();
    for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
    return result;
  }
}
