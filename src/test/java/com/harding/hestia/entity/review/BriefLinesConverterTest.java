package com.harding.hestia.entity.review;

import com.harding.hestia.service.crypto.TokenCipher;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BriefLinesConverterTest {

    private final BriefLinesConverter converter = new BriefLinesConverter(
            new TokenCipher(Base64.getEncoder().encodeToString(new byte[32])));

    @Test
    void aBriefFromBeforeTheSubjectAndDetailStaysReadable() {
        String stored = """
                [{"text":"Home insurance ends on 8 January.","memberId":1,"memberName":"Sam","todoId":null,"area":"insurance"}]""";

        assertThat(converter.convertToEntityAttribute(stored)).containsExactly(
                new BriefLine("Home insurance ends on 8 January.", null, null, 1L, "Sam", null, "insurance"));
    }

    @Test
    void aBriefComesBackAsItWasWritten() {
        List<BriefLine> lines = List.of(
                new BriefLine("Home insurance renews", "£39 more than last year", LocalDate.of(2027, 1, 8), null, null, null, "insurance"));

        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(lines))).isEqualTo(lines);
    }
}
