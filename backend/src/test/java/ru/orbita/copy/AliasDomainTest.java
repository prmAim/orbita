package ru.orbita.copy;

import static org.assertj.core.api.Assertions.*;

import java.util.HashMap;
import org.junit.jupiter.api.Test;

class AliasDomainTest {
  @Test
  void keyEqualityAndHashRespectBothAccountAndTrade() {
    var key = new SourceExecutionAliasId("account", "trade");
    var same = new SourceExecutionAliasId("account", "trade");
    assertThat(key).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(key).isNotEqualTo(new SourceExecutionAliasId("other", "trade"));
    assertThat(key).isNotEqualTo(new SourceExecutionAliasId("account", "other"));
    var map = new HashMap<SourceExecutionAliasId, String>();
    map.put(key, "execution");
    assertThat(map.get(same)).isEqualTo("execution");
  }
}
