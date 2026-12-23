package com.harding.hestia.service.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.service.mail.HouseholdMailService.FoundMail;
import com.harding.hestia.service.mail.HouseholdMailService.MailSearch;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolCallLabelsTest {

    private static final FoundMail MAIL = new FoundMail("1", "Alex", "Aviva", "Your renewal", Instant.EPOCH, List.of());

    @Test
    void aSearchOfOneInboxNamesItsOwnerAndCountsTheEmails() {
        assertThat(searchLabel("car insurance", search(List.of("Alex"), 3)))
                .isEqualTo("Searched Alex's inbox for “car insurance” · 3 emails");
    }

    @Test
    void aSearchOfSeveralInboxesCountsThem() {
        assertThat(searchLabel("from:aviva.co.uk", search(List.of("Alex", "Sam"), 1)))
                .isEqualTo("Searched 2 inboxes for “from:aviva.co.uk” · 1 email");
    }

    @Test
    void aLongGmailQueryShowsWithoutItsSyntaxAndShortened() {
        String query = "{\"car insurance\" \"motor insurance\" \"motor policy\" \"certificate of motor insurance\"}";

        assertThat(searchLabel(query, search(List.of("Alex"), 0)))
                .isEqualTo("Searched Alex's inbox for “car insurance motor insurance motor pol…” · 0 emails");
    }

    @Test
    void aSearchThatReachedNoInboxSaysSo() {
        assertThat(searchLabel("insurance", search(List.of(), 0))).isEqualTo("Could not search the inboxes");
    }

    @Test
    void aToolWithNoLabelShowsItsName() {
        assertThat(ToolCallLabels.describe("plan_holiday", arguments(Map.of()), null)).isEqualTo("Used plan holiday");
    }

    @Test
    void aRunningSearchShowsItsQuery() {
        assertThat(ToolCallLabels.running("search_mail", arguments(Map.of("query", "{\"car insurance\"}"))))
                .isEqualTo("Searching the inboxes for “car insurance”");
    }

    @Test
    void aRunningSearchWithNoQueryStillHasALabel() {
        assertThat(ToolCallLabels.running("search_mail", arguments(Map.of()))).isEqualTo("Searching the inboxes");
    }

    private static String searchLabel(String query, MailSearch result) {
        return ToolCallLabels.describe("search_mail", arguments(Map.of("query", query)), result);
    }

    private static MailSearch search(List<String> inboxes, int found) {
        return new MailSearch(Collections.nCopies(found, MAIL), inboxes, List.of());
    }

    private static ToolArguments arguments(Map<String, Object> values) {
        return new ToolArguments(values, new ObjectMapper());
    }
}
