package com.example.winecellar.web;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Vilka avvisade värden som får ligga kvar i ett talfält, och vilka som kräver ett textfält. */
class WineFormErrorsTest {

    @ParameterizedTest
    @ValueSource(strings = {"100001", "-200000", "1.5", ".5", "-.5", "1e9", "1E+9", "1.5e-3"})
    void skaBehållaTalfältetFörVärdenWebbläsarenKanVisa(String value) {
        WineFormErrors errors = new WineFormErrors();
        errors.quantity(value);

        assertThat(errors.messages()).containsKey("quantity");
        assertThat(errors.textFields()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"+100001", "1.", "1.e5", "-", "e5", "1e", "1e5e5", "1,5", " 100001", "1e999999999", "många"})
    void skaByteTillTextfältFörÖvrigaVärden(String value) {
        WineFormErrors errors = new WineFormErrors();
        errors.quantity(value);

        assertThat(errors.textFields()).containsExactly("quantity");
    }
}
