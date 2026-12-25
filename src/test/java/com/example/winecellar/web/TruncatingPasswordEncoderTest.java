package com.example.winecellar.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Lösenord över bcrypts 72 byte ska fungera som före WINE-70, även mot redan lagrade hashar. */
class TruncatingPasswordEncoderTest {

    private final TruncatingPasswordEncoder encoder = new TruncatingPasswordEncoder();

    /** Hasharna är skapade med Spring Security 6.3.3, versionen före uppgraderingen. */
    @ParameterizedTest
    @CsvSource({
            "a, 100, '', $2a$10$u7VONjlJtqjnJRCqAQC.meIDwPLj/RWhOWsoTEsjFqFoDeOBH8NDi",
            "a, 71, åäö, $2a$10$PyAubbedgQBMnS2lsuX7AO6ZMWZmIDHnpIjHfqovggMoyQgZnyaAO",
            "å, 50, '', $2a$10$O2.m9NbGWyWfCHrfX3Lx2eiT4S89720z72WabsSd.vKi2XiRrYGEy",
            "a, 0, kortösenord-123, $2a$10$.rIILT8Dg7NVTMh0GD268OD7gtZxFdli29oYtug/Nnnj3FSxLXz2W",
    })
    void skaGodtaHashFrånFöreUppgraderingen(String repeated, int times, String suffix, String oldHash) {
        String password = repeated.repeat(times) + suffix;

        assertThat(encoder.matches(password, "{bcrypt}" + oldHash)).isTrue();
    }

    @Test
    void skaKodaOchGodtaLångtLösenordMedFlerbytetecknetDelatAvBytegränsen() {
        // å är två byte: byte 72 är dess första halva.
        String password = "a".repeat(71) + "åäö";

        assertThat(encoder.matches(password, encoder.encode(password))).isTrue();
    }

    @Test
    void skaBaraBeaktaDeFörsta72Byten() {
        String hash = encoder.encode("a".repeat(72) + "ett");

        assertThat(encoder.matches("a".repeat(72) + "annat", hash)).isTrue();
        assertThat(encoder.matches("a".repeat(71), hash)).isFalse();
    }
}
