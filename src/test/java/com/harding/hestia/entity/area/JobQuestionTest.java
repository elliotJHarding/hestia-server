package com.harding.hestia.entity.area;

import com.harding.hestia.entity.area.JobQuestion.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The app can show each question that passes the check, and the agent reads what to correct in one that does not. */
class JobQuestionTest {

    private static final List<String> COMPANIES = List.of("British Gas", "Someone local");

    @ParameterizedTest
    @CsvSource({"YES_NO,Yes", "DATE,2027-01-12", "TIME,09:30", "AMOUNT,120", "AMOUNT,99.50", "TEXT,Greenstar 4000"})
    void aGuessInTheFormOfItsKindIsRight(Kind kind, String guess) {
        assertThatCode(question(kind, List.of(), List.of(guess), "last time")::check).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"YES_NO,Maybe,Yes or No", "DATE,12 January,2027-01-12", "TIME,morning,09:30", "AMOUNT,£120,in pounds"})
    void aGuessInAnotherFormIsRefusedWithTheRightForm(Kind kind, String guess, String advice) {
        assertRefused(question(kind, List.of(), List.of(guess), "last time"), advice);
    }

    @Test
    void optionsBelongToTheKindsThatShowThem() {
        assertThatCode(question(Kind.SEVERAL_OF, COMPANIES, COMPANIES, "last time")::check).doesNotThrowAnyException();
        assertRefused(question(Kind.ONE_OF, List.of(), List.of(), null), "needs 2 to 10 options");
        assertRefused(question(Kind.DATE, COMPANIES, List.of(), null), "takes no options");
        assertRefused(question(Kind.ONE_OF, COMPANIES, List.of("EDF"), "last time"), "not one of its options");
        assertRefused(question(Kind.ONE_OF, COMPANIES, COMPANIES, "last time"), "one suggested answer");
    }

    @Test
    void aGuessSaysWhatItIsBasedOn() {
        assertRefused(question(Kind.AMOUNT, List.of(), List.of("120"), null), "what it is based on");
        assertThat(question(Kind.AMOUNT, List.of(), List.of(), "last time").because()).isNull();
    }

    private static JobQuestion question(Kind kind, List<String> options, List<String> suggested, String because) {
        return new JobQuestion(kind, "What suits you?", options, suggested, because);
    }

    private static void assertRefused(JobQuestion question, String advice) {
        assertThatThrownBy(question::check).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(advice);
    }
}
