package com.harding.hestia.service.area;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.area.AreaIcon;
import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.Block.ItemList;
import com.harding.hestia.entity.area.Block.ListItem;
import com.harding.hestia.entity.area.Block.Notes;
import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class CustomHolidaysMoveIntegrationTest extends BaseControllerTest {

    @Autowired
    private CustomHolidaysMove move;
    @Autowired
    private CustomAreaRepository areas;
    @Autowired
    private TripRepository trips;

    private FamilyGroup household;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
    }

    @Test
    void theTripsOfTheAgentsAreaMoveWithBothDatesAndTheirSourceAndTheAreaGoes() {
        agentMadeHolidays(new ItemList(UUID.randomUUID(), "Upcoming trips", List.of(
                new ListItem("Forest week", "6–10 July 2027 · Leave calendar", LocalDate.of(2027, 7, 6)),
                new ListItem("Seaside", "30 July–3 August 2027 · Family calendar", LocalDate.of(2027, 7, 30)),
                new ListItem("Lodge", "4–6 June 2027 · Forest Lodges email", LocalDate.of(2027, 6, 4)))));

        move.run(null);
        move.run(null);

        assertThat(trips.findAllByHousehold(household))
                .extracting(Trip::getName, Trip::getStartsOn, Trip::getEndsOn, Trip::getDatesSource, Trip::getDatesBasis, Trip::getPlace)
                .containsExactlyInAnyOrder(
                        tuple("Forest week", LocalDate.of(2027, 7, 6), LocalDate.of(2027, 7, 10), DateSource.CALENDAR, "Leave calendar", null),
                        tuple("Seaside", LocalDate.of(2027, 7, 30), LocalDate.of(2027, 8, 3), DateSource.CALENDAR, "Family calendar", null),
                        tuple("Lodge", LocalDate.of(2027, 6, 4), LocalDate.of(2027, 6, 6), DateSource.EMAIL, "Forest Lodges email", null));
        assertThat(areas.findAllByHouseholdOrderByName(household)).isEmpty();
    }

    @Test
    void aDetailThatIsNotARangeOfDaysBecomesANote() {
        agentMadeHolidays(new ItemList(UUID.randomUUID(), null, List.of(
                new ListItem("Some day", "Ask about the cottage", null),
                new ListItem("Odd", "6–41 July 2027", LocalDate.of(2027, 7, 6)))));

        move.run(null);

        assertThat(trips.findAllByHousehold(household)).extracting(Trip::getEndsOn, Trip::getNotes)
                .containsExactlyInAnyOrder(tuple(null, "Ask about the cottage"), tuple(null, "6–41 July 2027"));
    }

    @Test
    void whatIsNotATripStaysInAnAreaOfItsOwn() {
        agentMadeHolidays(new Notes(UUID.randomUUID(), null, "The roof box is in the loft."));

        move.run(null);

        assertThat(areas.findAllByHouseholdOrderByName(household)).singleElement().satisfies(rest -> {
            assertThat(rest.getKey()).isEqualTo("holiday-notes");
            assertThat(rest.getBlocks()).extracting(Block::id).hasSize(1);
        });
    }

    private void agentMadeHolidays(Block... blocks) {
        CustomArea area = new CustomArea(household, "holidays");
        area.setName("Holidays");
        area.setIcon(AreaIcon.PLANE);
        area.setPurpose("Keep track of trips.");
        area.setBlocks(List.of(blocks));
        area.setLastChange(Actor.AGENT.changeNow());
        areas.save(area);
    }
}
