package com.example.winecellar.web;

import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * BCrypt använder bara lösenordets första 72 BYTE. Spring Security före 6.3.8 hashade längre lösenord
 * utan anmärkning; senare versioner kastar IllegalArgumentException vid kodning (men inte vid jämförelse).
 * Den här klassen behåller det gamla beteendet (WINE-70): kapningen görs på byte-nivå, även mitt i ett
 * flerbytetecken, eftersom det är exakt så jämförelsen och redan lagrade hashar fungerar. Allt annat
 * delegeras till Spring Securitys standardkodare.
 */
class TruncatingPasswordEncoder implements PasswordEncoder {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final PasswordEncoder delegate = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    @Override
    public String encode(CharSequence rawPassword) {
        byte[] bytes = rawPassword.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= BCRYPT_MAX_BYTES) {
            return delegate.encode(rawPassword);
        }
        // Samma prefix och kostnad (gensalt-standard, 10) som delegatens bcrypt.
        return "{bcrypt}" + BCrypt.hashpw(Arrays.copyOf(bytes, BCRYPT_MAX_BYTES), BCrypt.gensalt());
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return delegate.matches(rawPassword, encodedPassword);
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }
}
