package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.harding.hestia.dto.area.AreaDtos.TripInput;
import com.harding.hestia.dto.area.AreaDtos.TripView;
import com.harding.hestia.entity.area.BookingKind;
import com.harding.hestia.entity.area.BookingState;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.TripBooking;
import com.harding.hestia.service.area.TripService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.entity.area.BookingKind.*;
import static com.harding.hestia.entity.area.BookingState.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TripControllerIntegrationTest extends AreaControllerTestBase {

    private static final LocalDate START = LocalDate.now().plusDays(40);
    private static final LocalDate END = START.plusDays(4);

    private static final Map<String, Object> FOREST = Map.of("name", "Forest week", "place", "Sherwood Forest",
            "startsOn", START.toString(), "endsOn", END.toString(), "who", "Alex and Sam",
            "bookings", List.of(Map.of("kind", "STAY", "state", "BOOKED", "name", "Lodge", "price", 549)));

    @Autowired
    private TripService trips;

    @Test
    void aMemberAddsAndChangesATripThatTheWholeHouseholdSees() throws Exception {
        String forest = created(alex, "/trips", FOREST);

        putAs(sam, "/trips/" + forest, with(FOREST, Map.of("who", "Everyone")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastChange.name").value("Sam"));

        getAs(alex, "/trips")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].who").value("Everyone"))
                .andExpect(jsonPath("$[0].datesSource").value("MEMBER"))
                .andExpect(jsonPath("$[0].bookings[0].source").value("MEMBER"));
        getAs(olly, "/trips").andExpect(jsonPath("$.length()").value(0));
        putAs(olly, "/trips/" + forest, FOREST).andExpect(status().isNotFound());
    }

    @Test
    void tripsComeInDateOrderWithUnknownDatesLast() throws Exception {
        created(alex, "/trips", Map.of("name", "Some day"));
        created(alex, "/trips", FOREST);
        created(alex, "/trips", Map.of("name", "Sooner", "startsOn", START.minusDays(9).toString()));

        getAs(alex, "/trips").andExpect(jsonPath("$[*].name").value(contains("Sooner", "Forest week", "Some day")));
    }

    @Test
    void theStatusesSayWhatIsSortedAndOnlyWhatIsStillToBookHasAColour() throws Exception {
        created(alex, "/trips", with(FOREST, Map.of("bookings", List.of(
                Map.of("kind", "TRAVEL", "state", "NOT_NEEDED", "name", "Drive there"),
                Map.of("kind", "STAY", "state", "BOOKED", "name", "Lodge"),
                Map.of("kind", "ACTIVITY", "state", "BOOKED", "name", "Archery"),
                Map.of("kind", "ACTIVITY", "state", "TO_BOOK", "name", "Dinner")))));

        getAs(alex, "/trips")
                .andExpect(jsonPath("$[0].statuses.travel.state").value("NOT_NEEDED"))
                .andExpect(jsonPath("$[0].statuses.stay.tone").value("OK"))
                .andExpect(jsonPath("$[0].statuses.activities.state").value("TO_BOOK"))
                .andExpect(jsonPath("$[0].statuses.activities.tone").value("SOON"))
                .andExpect(jsonPath("$[0].statuses.car.state").doesNotExist())
                .andExpect(jsonPath("$[0].statuses.car.tone").value("UNKNOWN"));
    }

    @Test
    void aTripShowsInTheDatesComingUpWithItsLastDay() throws Exception {
        created(alex, "/trips", FOREST);

        getAs(sam, "/areas/upcoming?days=90")
                .andExpect(jsonPath("$[0].title").value("Forest week"))
                .andExpect(jsonPath("$[0].area").value("holidays"))
                .andExpect(jsonPath("$[0].date").value(START.toString()))
                .andExpect(jsonPath("$[0].endsOn").value(END.toString()));
    }

    @Test
    void aTripCannotEndBeforeItStarts() throws Exception {
        postAs(alex, "/trips", with(FOREST, Map.of("endsOn", START.minusDays(1).toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("endsOn cannot be before startsOn")));
    }

    @Test
    void aDeletedTripTakesItsTodosWithIt() throws Exception {
        String forest = created(alex, "/trips", FOREST);
        created(alex, "/todos", Map.of("title", "Book archery", "tripId", forest));
        created(alex, "/todos", Map.of("title", "Buy milk"));

        deleteAs(alex, "/trips/" + forest).andExpect(status().isNoContent());

        getAs(alex, "/trips").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/todos").andExpect(jsonPath("$[*].title").value(contains("Buy milk")));
    }

    @Test
    void aMemberOwnsOnlyTheFactsThatTheyChange() throws Exception {
        TripView found = agentSaves(forest().dates(START, END, DateSource.CALENDAR, "Family calendar")
                .place("Sherwood Forest", "Forest Lodges email, 3 Sep 2026")
                .booking(booking(STAY, BOOKED, "Lodge", "AB 123")).booking(booking(ACTIVITY, TO_BOOK, "Archery", null)).build());

        Map<String, Object> edited = objectMapper.convertValue(found, Map.class);
        JsonNode bookings = objectMapper.valueToTree(found.bookings());
        ((ObjectNode) bookings.get(1)).put("state", "BOOKED");
        putAs(alex, "/trips/" + found.id(), with(tripFields(edited), Map.of("place", "Kielder Forest", "bookings", bookings)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datesSource").value("CALENDAR"))
                .andExpect(jsonPath("$.datesBasis").value("Family calendar"))
                .andExpect(jsonPath("$.placeSource").value("MEMBER"))
                .andExpect(jsonPath("$.placeBasis").doesNotExist())
                .andExpect(jsonPath("$.bookings[0].source").value("EMAIL"))
                .andExpect(jsonPath("$.bookings[1].source").value("MEMBER"));
    }

    @Test
    void theAgentAddsToTheTripOnTheSameDaysAndKeepsItsName() throws Exception {
        String forest = created(alex, "/trips", FOREST);

        TripView again = agentSaves(new TripBuilder("Forest Lodges break").dates(START, END, DateSource.EMAIL, null)
                .booking(booking(ACTIVITY, TO_BOOK, "Archery", null)).build());

        assertThat(again.id()).hasToString(forest);
        assertThat(again.name()).isEqualTo("Forest week");
        assertThat(again.who()).isEqualTo("Alex and Sam");
        assertThat(again.bookings()).extracting(TripBooking::name).containsExactly("Lodge", "Archery");
    }

    @Test
    void twoTripsOnTheSameDaysToDifferentPlacesStayApart() {
        agentSaves(forest().place("Sherwood Forest", null).build());
        agentSaves(new TripBuilder("Leeds").place("Leeds", null).build());

        assertThat(trips.list(household())).extracting(TripView::place).containsExactlyInAnyOrder("Sherwood Forest", "Leeds");
    }

    @Test
    void theJourneyThereAndBackShareAReferenceButStayTwoBookings() {
        TripBooking there = flight("Flight to Nice", START);
        TripBooking back = flight("Flight home", END);

        agentSaves(forest().booking(there).booking(back).build());
        TripView again = agentSaves(forest().booking(there).booking(back).build());

        assertThat(again.bookings()).extracting(TripBooking::name).containsExactly("Flight to Nice", "Flight home");
    }

    @Test
    void inAMembersBookingTheAgentFillsOnlyWhatIsEmptyAndMarksItBooked() throws Exception {
        created(alex, "/trips", with(FOREST, Map.of("bookings", List.of(
                Map.of("kind", "STAY", "state", "TO_BOOK", "name", "Lodge", "price", 500)))));

        TripBooking lodge = agentSaves(forest().booking(new TripBooking(null, STAY, BOOKED, "Lodge", "Forest Lodges",
                "AB 123", null, null, null, new BigDecimal("549"), true, DateSource.EMAIL, "Forest Lodges email"))
                .build()).bookings().getFirst();

        assertThat(lodge.state()).isEqualTo(BOOKED);
        assertThat(lodge.reference()).isEqualTo("AB 123");
        assertThat(lodge.price()).isEqualByComparingTo("500");
        assertThat(lodge.source()).isEqualTo(DateSource.MEMBER);
    }

    @Test
    void theAgentCannotChangeDatesThatAMemberSet() throws Exception {
        UUID forest = UUID.fromString(created(alex, "/trips", FOREST));
        TripInput moved = forest().dates(START.plusDays(1), END, DateSource.EMAIL, null).build();

        assertThatThrownBy(() -> trips.saveFromAgent(household(), forest, moved, Set.of()))
                .hasMessageContaining("set by a member");
    }

    @Test
    void theAgentEmptiesAPlaceThatIsWrong() {
        TripView guessed = agentSaves(forest().place("York", null).build());

        TripView emptied = trips.saveFromAgent(household(), guessed.id(), new TripBuilder(null).dates(null, null, null, null).build(),
                Set.of("place"));

        assertThat(emptied.place()).isNull();
        assertThat(emptied.startsOn()).isEqualTo(START);
    }

    private TripView agentSaves(TripInput trip) {
        return trips.saveFromAgent(household(), null, trip, Set.of());
    }

    private UUID household() {
        return alex.getFamilyGroup().getUuid();
    }

    /** What the app sends back: the trip without what the server works out. */
    private static Map<String, Object> tripFields(Map<String, Object> view) {
        view.keySet().removeAll(Set.of("id", "statuses", "pictureMadeAt", "lastChange"));
        return view;
    }

    private static TripBooking booking(BookingKind kind, BookingState state, String name, String reference) {
        return new TripBooking(null, kind, state, name, null, reference, null, null, null, null, null, DateSource.EMAIL, null);
    }

    private static TripBooking flight(String name, LocalDate on) {
        return new TripBooking(null, TRAVEL, BOOKED, name, "Example Air", "XYZ789", null, on, null, null, null, DateSource.EMAIL, null);
    }

    private static TripBuilder forest() {
        return new TripBuilder("Forest week");
    }

    /** A trip from START to END. */
    private static class TripBuilder {
        private final String name;
        private final List<TripBooking> bookings = new ArrayList<>();
        private LocalDate startsOn = START;
        private LocalDate endsOn = END;
        private DateSource datesSource;
        private String datesBasis;
        private String place;
        private String placeBasis;

        TripBuilder(String name) {
            this.name = name;
        }

        TripBuilder dates(LocalDate from, LocalDate to, DateSource source, String basis) {
            startsOn = from;
            endsOn = to;
            datesSource = source;
            datesBasis = basis;
            return this;
        }

        TripBuilder place(String place, String basis) {
            this.place = place;
            this.placeBasis = basis;
            return this;
        }

        TripBuilder booking(TripBooking booking) {
            bookings.add(booking);
            return this;
        }

        TripInput build() {
            return new TripInput(name, startsOn, endsOn, datesSource, datesBasis, place, null, placeBasis, null, null, null, bookings);
        }
    }
}
