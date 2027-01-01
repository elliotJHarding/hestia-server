package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.dto.area.AreaDtos.TripInput;
import com.harding.hestia.dto.area.AreaDtos.TripView;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.TripPictureRepository;
import com.harding.hestia.repository.TripPictureRepository.PictureStamp;
import com.harding.hestia.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.harding.hestia.service.area.Fields.*;

/** The Holidays area: the household's trips. Members and the agent write through here. */
@Service
public class TripService {

    /** What the agent can empty by name. "dates" is both dates. */
    public static final Set<String> CLEARABLE = Set.of("dates", "place");

    /** Trips often stand only in a calendar. */
    static final Set<DateSource> AGENT_SOURCES = EnumSet.of(DateSource.EMAIL, DateSource.CALENDAR, DateSource.ESTIMATED);

    private static final Logger log = LoggerFactory.getLogger(TripService.class);
    private static final Comparator<Trip> BY_DATE = Comparator
            .comparing(Trip::getStartsOn, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Trip::getName);

    private final TripRepository tripRepository;
    private final TripPictureRepository pictureRepository;
    private final TodoRepository todoRepository;
    private final Households households;

    public TripService(TripRepository tripRepository, TripPictureRepository pictureRepository,
                       TodoRepository todoRepository, Households households) {
        this.tripRepository = tripRepository;
        this.pictureRepository = pictureRepository;
        this.todoRepository = todoRepository;
        this.households = households;
    }

    @Transactional(readOnly = true)
    public List<TripView> list(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        Map<UUID, Instant> pictures = picturesOf(household);
        LocalDate today = LocalDate.now();
        return tripRepository.findAllByHousehold(household).stream()
                .sorted(BY_DATE)
                .map(trip -> view(trip, pictures.get(trip.getId()), today))
                .toList();
    }

    @Transactional(readOnly = true)
    public TripView get(UUID householdId, UUID id) {
        return viewOf(find(households.get(householdId), id));
    }

    /** A member adds a trip, or with an id replaces every field of one. */
    @Transactional
    public TripView save(UUID householdId, UUID id, TripInput input, Actor member) {
        FamilyGroup household = households.get(householdId);
        Trip trip = id == null ? new Trip(household) : find(household, id);
        TripInput given = required("trip", input);
        apply(trip, given, member);
        trip.setBookings(TripBookings.fromMember(trip.getBookings(), given.bookings()));
        return saved(trip, member);
    }

    /**
     * The agent adds a trip or adds to one. The fields that it leaves out keep their values, and its bookings join
     * those that the trip has. With no id, a trip that the household already has changes: see {@link #isSameTrip}.
     *
     * @param clear what to empty when input leaves it out, from {@link #CLEARABLE}
     */
    @Transactional
    public TripView saveFromAgent(UUID householdId, UUID id, TripInput input, Set<String> clear) {
        FamilyGroup household = households.get(householdId);
        TripInput given = required("trip", input);
        Optional<Trip> known = id != null
                ? Optional.of(find(household, id))
                : tripRepository.findAllByHousehold(household).stream().filter(trip -> isSameTrip(trip, given)).findFirst();
        Trip trip = known.orElseGet(() -> new Trip(household));
        apply(trip, known.map(kept -> keepingWhatIsLeftOut(given, kept, id == null, clear)).orElse(given), Actor.AGENT);
        trip.setBookings(TripBookings.withAgents(trip.getBookings(), given.bookings()));
        TripView view = saved(trip, Actor.AGENT);
        log.info("Agent saved trip {} in household {}", view.id(), householdId);
        return view;
    }

    /** The trip's todos go too. */
    @Transactional
    public void delete(UUID householdId, UUID id) {
        Trip trip = find(households.get(householdId), id);
        todoRepository.deleteAllByTrip(trip);
        tripRepository.delete(trip);
    }

    Trip find(FamilyGroup household, UUID id) {
        return tripRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no trip " + id + "."));
    }

    /**
     * The same days, or the same name on days that overlap. Two trips can share their days, when the members go to
     * different places. Why: a calendar and an email name the same trip in different words.
     */
    private static boolean isSameTrip(Trip trip, TripInput given) {
        if (trip.getPlace() != null && given.place() != null && !trip.getPlace().equalsIgnoreCase(given.place().strip())) {
            return false;
        }
        Days days = Days.of(trip);
        Days givenDays = new Days(given.startsOn(), given.endsOn());
        return days.equals(givenDays) && days.from() != null
                || trip.getName().equalsIgnoreCase(given.name() == null ? null : given.name().strip()) && days.overlap(givenDays);
    }

    private static TripInput keepingWhatIsLeftOut(TripInput input, Trip kept, boolean keepName, Set<String> clear) {
        boolean sameStart = input.startsOn() == null || input.startsOn().equals(kept.getStartsOn());
        boolean clearDates = clear.contains("dates") && input.startsOn() == null;
        // The agent often sends a member's fact back with a source of its own. The fact stays the member's.
        boolean membersDates = kept.getDatesSource() == DateSource.MEMBER;
        boolean membersPlace = kept.getPlaceSource() == DateSource.MEMBER;
        return new TripInput(
                keepName ? kept.getName() : orKept(input.name(), kept.getName()),
                orKept("dates", input.startsOn(), kept.getStartsOn(), clear),
                // A new start with no end makes the old end wrong, so it goes.
                sameStart && !clearDates ? orKept(input.endsOn(), kept.getEndsOn()) : input.endsOn(),
                membersDates ? null : input.datesSource(), membersDates ? null : input.datesBasis(),
                orKept("place", input.place(), kept.getPlace(), clear),
                membersPlace ? null : input.placeSource(), membersPlace ? null : input.placeBasis(),
                orKept(input.address(), kept.getAddress()),
                orKept(input.who(), kept.getWho()),
                orKept(input.notes(), kept.getNotes()),
                input.bookings());
    }

    private static void apply(Trip trip, TripInput input, Actor actor) {
        trip.setName(required("name", input.name()));

        Days stored = Days.of(trip).orNull();
        Days days = new Days(input.startsOn(), input.endsOn()).checked("").orNull();
        trip.setDatesBasis(DateSources.basisAfter("dates", stored, trip.getDatesBasis(), days, input.datesBasis(), actor));
        trip.setDatesSource(DateSources.after("dates", stored, trip.getDatesSource(), days, input.datesSource(),
                AGENT_SOURCES, actor));
        trip.setStartsOn(input.startsOn());
        trip.setEndsOn(input.endsOn());

        String place = optional("place", input.place());
        trip.setPlaceBasis(DateSources.basisAfter("place", trip.getPlace(), trip.getPlaceBasis(), place, input.placeBasis(), actor));
        trip.setPlaceSource(DateSources.after("place", trip.getPlace(), trip.getPlaceSource(), place, input.placeSource(),
                AGENT_SOURCES, actor));
        trip.setPlace(place);

        trip.setAddress(optional("address", input.address()));
        trip.setWho(optional("who", input.who()));
        trip.setNotes(optionalLong("notes", input.notes()));
    }

    private TripView saved(Trip trip, Actor actor) {
        trip.setLastChange(actor.changeNow());
        return viewOf(tripRepository.save(trip));
    }

    private TripView viewOf(Trip trip) {
        return view(trip, picturesOf(trip.getHousehold()).get(trip.getId()), LocalDate.now());
    }

    private Map<UUID, Instant> picturesOf(FamilyGroup household) {
        return pictureRepository.findStampsByHousehold(household).stream()
                .collect(Collectors.toMap(PictureStamp::getTripId, PictureStamp::getMadeAt));
    }

    private static TripView view(Trip trip, Instant pictureMadeAt, LocalDate today) {
        return new TripView(trip.getId(), trip.getName(), trip.getStartsOn(), trip.getEndsOn(), trip.getDatesSource(),
                trip.getDatesBasis(), trip.getPlace(), trip.getPlaceSource(), trip.getPlaceBasis(), trip.getAddress(),
                trip.getWho(), trip.getNotes(), List.copyOf(trip.getBookings()), Statuses.ofTrip(trip, today),
                pictureMadeAt, Source.of(trip.getLastChange()));
    }
}
