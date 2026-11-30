package ru.orbita.control;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ControlDomainTest {
  @Test
  void runningModesDoNotRequirePersistence() {
    var state = new ControlState();
    assertThat(state.running()).isFalse();
    for (String mode : new String[] {"SHADOW", "AUTOMATIC"}) {
      state.setMode(mode);
      assertThat(state.running()).isTrue();
    }
    state.setMode("STOPPED");
    assertThat(state.running()).isFalse();
  }

  @Test
  void qualificationRequiresBothSidesAndCurrentAlgorithm() {
    var state = new ControlState();
    state.setShadowVersion("current");
    state.setShadowBuyChecked(true);
    assertThat(state.shadowQualified("current")).isFalse();
    state.setShadowSellChecked(true);
    assertThat(state.shadowQualified("current")).isTrue();
    assertThat(state.shadowQualified("changed")).isFalse();
    state.setShadowBuyChecked(false);
    assertThat(state.shadowQualified("current")).isFalse();
  }
}
