package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.TripInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.BookingKind;
import com.harding.hestia.entity.area.BookingState;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.service.area.TripService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/** The Holidays area tools, for the main agent only: the household's trips and their bookings. */
@Component
public class TripTools implements McpToolSet {

    private static final String BASIS = "The source in a few words, at most 200 characters, like 'Family calendar' or "
            + "'Lakeside Lodges email, 2 Mar 2026'. Members see it only on the trip's own screen.";

    private final TripService trips;
    private final McpTools mcpTools;

    public TripTools(TripService trips, McpTools mcpTools) {
        this.trips = trips;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("list_trips",
                        "The household's trips (the Holidays area), past ones included, by start date: where, when, who "
                                + "goes, the bookings, and what is sorted: travel, stay, car and activities.",
                        Map.of(),
                        (household, args) -> trips.list(household)),
                mcpTools.record("save_trip",
                        "Adds a trip to the Holidays area, or with id, adds to one. The fields you leave out keep their "
                                + "values, and your bookings join those that the trip has. With no id, a trip on the same "
                                + "days, or with the same name on days that overlap, changes instead. Read list_trips first.",
                        tripProperties(), List.of(),
                        (household, args) -> trips.saveFromAgent(household, args.uuid("id"),
                                args.as(TripInput.class, "id", "clear"), args.names("clear", TripService.CLEARABLE))));
    }

    private static Map<String, Object> tripProperties() {
        return Map.ofEntries(
                entry("id", id("The trip's id from list_trips. Leave out to add a trip.")),
                entry("name", string("What the household calls it, like 'Lakeside Lodges' or 'Weekend in York'. Required for a new trip.")),
                entry("startsOn", date("The day they leave. Give endsOn with it.")),
                entry("endsOn", date("The day they come back.")),
                entry("datesSource", source()),
                entry("datesBasis", string(BASIS)),
                entry("place", string("Where, as a name that a map finds, like 'Lakeside Lodges Keswick'. Leave it out "
                        + "when nothing says where: never guess it from the trip's name.")),
                entry("placeSource", source()),
                entry("placeBasis", string(BASIS)),
                entry("address", string("The address to drive to.")),
                entry("who", string("Who goes, like 'Alex and Sam'. Leave it out when you do not know.")),
                entry("notes", string("What a member needs to know and no field holds, at most 2,000 characters.")),
                entry("bookings", arrayOf("The parts of the trip that are booked, or that somebody must still book.", Map.ofEntries(
                        entry("id", id("The booking's id from list_trips, to change it. Leave out to add one.")),
                        entry("kind", oneOf("TRAVEL: flights, trains, a ferry, or the drive. STAY. CAR: a hire car or "
                                + "parking. ACTIVITY: what to do there, meals included.", BookingKind.values())),
                        entry("state", oneOf("BOOKED. TO_BOOK: somebody must still sort it. NOT_NEEDED: nothing to book, "
                                + "like a drive in their own car or a stay with friends.", BookingState.values())),
                        entry("name", string("Like 'Two-bedroom lodge', 'Flight to Nice' or 'Drive there'. Clear alone.")),
                        entry("provider", string("The company, like 'Lakeside Lodges'.")),
                        entry("reference", string("The booking reference.")),
                        entry("detail", string("One line that a member needs on the day, like 'Check in from 16:00'.")),
                        entry("startsOn", date("The day of the journey, or the first day.")),
                        entry("endsOn", date("The last day. Optional.")),
                        entry("price", number("The whole price, in pounds.")),
                        entry("paid", bool("True when it is paid in full, false when something is still to pay.")),
                        entry("source", source()),
                        entry("basis", string(BASIS))), "kind", "state", "name")),
                entry("clear", array("What to empty: 'dates' or 'place'. Use it when one is wrong and you do not know "
                        + "the right one.", oneOf("dates or place.", TripService.CLEARABLE.stream().sorted().toArray(String[]::new)))));
    }

    private static Map<String, Object> source() {
        return oneOf("EMAIL, CALENDAR, or ESTIMATED when you worked it out. Default: EMAIL.",
                DateSource.EMAIL, DateSource.CALENDAR, DateSource.ESTIMATED);
    }
}
