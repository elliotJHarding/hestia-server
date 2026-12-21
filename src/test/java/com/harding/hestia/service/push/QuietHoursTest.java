package com.harding.hestia.service.push;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class QuietHoursTest {

    private final QuietHours quietHours =
            new QuietHours(LocalTime.of(22, 0), LocalTime.of(7, 0), ZoneId.of("Europe/London"));

    @ParameterizedTest(name = "{0} is quiet: {1}")
    @CsvSource({
            "2026-12-21T21:59:59Z, false",
            "2026-12-21T22:00:00Z, true",
            "2026-12-22T03:00:00Z, true",
            "2026-12-22T06:59:59Z, true",
            "2026-12-22T07:00:00Z, false",
            // British Summer Time: 21:00 UTC is 22:00 in London.
            "2026-07-01T21:00:00Z, true",
            "2026-07-01T06:00:00Z, false"})
    void theNightIsQuietInTheHouseholdsTimeZone(Instant at, boolean quiet) {
        assertThat(quietHours.isQuiet(at)).isEqualTo(quiet);
    }
}
