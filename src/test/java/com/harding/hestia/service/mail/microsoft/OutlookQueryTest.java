package com.harding.hestia.service.mail.microsoft;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class OutlookQueryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            insurance                                      | insurance
            insurance renewal                              | (insurance AND renewal)
            "car insurance"                                | "car insurance"
            follow-up                                      | "follow-up"
            from:tesco.com newer_than:7d                   | (from:tesco.com AND received>=2026-12-16)
            from:@tesco.com                                | from:tesco.com
            subject:"Your order"                           | subject:"Your order"
            subject:(insurance renewal) after:2025/11/01   | ((subject:insurance AND subject:renewal) AND received>=2025-11-01)
            from:(aviva OR axa) newer_than:13m             | ((from:aviva OR from:axa) AND received>=2025-11-23)
            mot OR "road tax" car                          | ((mot OR "road tax") AND car)
            {from:aviva subject:policy} before:2026-01-31  | ((from:aviva OR subject:policy) AND received<2026-01-31)
            has:attachment filename:pdf older_than:1y      | (hasAttachments:true AND attachment:pdf AND received<2025-12-23)
            school -newsletter                             | (school AND NOT newsletter)
            school -from:(shop.com offers.com)             | (school AND NOT (from:shop.com AND from:offers.com))
            Re:Zero                                        | "Re:Zero"
            """)
    void aGmailQueryBecomesAnOutlookQuery(String gmail, String outlook) {
        assertThat(OutlookQuery.fromGmail(gmail, TODAY)).isEqualTo(outlook);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            in:inbox tesco                                  | tesco
            tesco -category:promotions -in:(spam trash)     | tesco
            tesco (in:anywhere OR from:aviva)               | tesco
            in:anywhere                                     | ``
            """)
    void aFilterThatOnlyLeavesOutGmailsOwnFoldersIsDropped(String gmail, String outlook) {
        assertThat(OutlookQuery.fromGmail(gmail, TODAY)).isEqualTo(outlook);
    }

    @ParameterizedTest
    @ValueSource(strings = {"is:unread tesco", "label:bills", "category:updates", "in:sent", "larger:5M", "has:drive"})
    void aFilterThatOutlookDoesNotHaveIsRefused(String gmail) {
        assertThatIllegalArgumentException().isThrownBy(() -> OutlookQuery.fromGmail(gmail, TODAY))
                .withMessageStartingWith("Outlook has no filter '");
    }

    @ParameterizedTest
    @ValueSource(strings = {"after:yesterday", "newer_than:week"})
    void aWrongDateIsRefused(String gmail) {
        assertThatIllegalArgumentException().isThrownBy(() -> OutlookQuery.fromGmail(gmail, TODAY));
    }
}
