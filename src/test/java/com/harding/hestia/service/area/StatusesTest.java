package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.StatusView.State;
import com.harding.hestia.dto.area.AreaDtos.StatusView.Tone;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.PolicyStatus;
import com.harding.hestia.entity.area.Vehicle;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class StatusesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Test
    void aDateIsDueSoonFor30DaysAndOverdueTheDayAfter() {
        assertThat(Statuses.ofDate(TODAY.plusDays(31), TODAY).state()).isEqualTo(State.OK);
        assertThat(Statuses.ofDate(TODAY.plusDays(30), TODAY).state()).isEqualTo(State.DUE_SOON);
        assertThat(Statuses.ofDate(TODAY, TODAY).state()).isEqualTo(State.DUE_SOON);
        assertThat(Statuses.ofDate(TODAY.minusDays(1), TODAY))
                .satisfies(status -> assertThat(status.state()).isEqualTo(State.OVERDUE))
                .satisfies(status -> assertThat(status.days()).isEqualTo(-1));
        assertThat(Statuses.ofDate(null, TODAY).tone()).isEqualTo(Tone.UNKNOWN);
    }

    @Test
    void aServiceIsOverdueAtItsDistanceEvenBeforeItsDate() {
        Vehicle car = new Vehicle(null);
        car.setServiceDue(TODAY.plusDays(100));
        car.setServiceDueKm(80_000);
        car.setMileageKm(82_273);

        assertThat(Statuses.service(car, TODAY).state()).isEqualTo(State.OVERDUE);
    }

    @Test
    void anUnpaidPolicyIsAProblemBeforeAnythingElse() {
        InsurancePolicy policy = policy(PolicyStatus.ENDED, TODAY.plusDays(10));

        assertThat(Statuses.ofPolicy(policy, true, TODAY).state()).isEqualTo(State.PAYMENT_FAILED);
    }

    @Test
    void anEndedPolicyIsHistoryButLeavesItsCarWithNoCover() {
        InsurancePolicy policy = policy(PolicyStatus.ENDED, TODAY.plusDays(100));

        assertThat(Statuses.ofPolicy(policy, false, TODAY).tone()).isEqualTo(Tone.UNKNOWN);
        assertThat(Statuses.carInsurance(policy, false, TODAY).tone()).isEqualTo(Tone.PROBLEM);
    }

    @Test
    void aNearRenewalShowsBeforeNotConfirmed() {
        assertThat(Statuses.ofPolicy(policy(PolicyStatus.UNCONFIRMED, TODAY.plusDays(19)), false, TODAY).state())
                .isEqualTo(State.DUE_SOON);
        assertThat(Statuses.ofPolicy(policy(PolicyStatus.UNCONFIRMED, TODAY.plusDays(200)), false, TODAY).state())
                .isEqualTo(State.NOT_CONFIRMED);
    }

    private static InsurancePolicy policy(PolicyStatus status, LocalDate renewal) {
        InsurancePolicy policy = new InsurancePolicy(null);
        policy.setStatus(status);
        policy.setRenewalDate(renewal);
        return policy;
    }
}
