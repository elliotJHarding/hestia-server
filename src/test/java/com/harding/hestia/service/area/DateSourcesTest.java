package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.DateSource;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DateSourcesTest {

    private static final LocalDate RENEWAL = LocalDate.of(2027, 1, 8);

    @Test
    void theAgentCanChangeADateThatWasSavedBeforeSourcesExisted() {
        DateSource source = DateSources.after("renewalDate", RENEWAL, null, RENEWAL.plusDays(1), null, Actor.AGENT);

        assertThat(source).isEqualTo(DateSource.EMAIL);
    }
}
