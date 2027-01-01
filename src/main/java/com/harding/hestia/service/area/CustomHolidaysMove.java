package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.Block.ItemList;
import com.harding.hestia.entity.area.Block.ListItem;
import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Holidays was an area that the agent made, with the same key, before it was built in (2027-01-01). At the start, its
 * trips move to the built-in area, and the old area goes. Its chats stay: they hold only the key. Nobody can make an
 * area with this key again, so the next start finds nothing.
 */
@Component
class CustomHolidaysMove implements ApplicationRunner {

    static final String KEY = "holidays";
    static final String KEY_OF_THE_REST = "holiday-notes";

    private static final Logger log = LoggerFactory.getLogger(CustomHolidaysMove.class);

    /** The agent wrote "6–10 July 2027 · Family calendar" and "30 July–3 August 2027 · Family calendar". */
    private static final Pattern DAYS_THEN_BASIS = Pattern.compile(
            "\\d{1,2}(?: \\p{L}+)?(?: \\d{4})?\\s*[–-]\\s*(?<end>\\d{1,2} \\p{L}+ \\d{4})(?:\\s*·\\s*(?<basis>.*))?");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);

    private final CustomAreaRepository areas;
    private final TripRepository trips;

    CustomHolidaysMove(CustomAreaRepository areas, TripRepository trips) {
        this.areas = areas;
        this.trips = trips;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        areas.findAllByKey(KEY).forEach(this::move);
    }

    private void move(CustomArea holidays) {
        List<Trip> moved = holidays.getBlocks().stream()
                .filter(ItemList.class::isInstance)
                .flatMap(list -> ((ItemList) list).items().stream())
                .map(item -> tripOf(item, holidays))
                .toList();
        trips.saveAll(moved);
        keepTheRest(holidays);
        areas.delete(holidays);
        log.info("Moved {} trips from the agent's area to Holidays in household {}", moved.size(), holidays.getHousehold().getUuid());
    }

    private static Trip tripOf(ListItem item, CustomArea holidays) {
        Trip trip = new Trip(holidays.getHousehold());
        trip.setName(item.text());
        trip.setStartsOn(item.date());
        trip.setLastChange(holidays.getLastChange());

        Matcher detail = DAYS_THEN_BASIS.matcher(item.detail() == null ? "" : item.detail());
        boolean readable = item.date() != null && detail.matches();
        LocalDate end = readable ? dayOf(detail.group("end")) : null;
        if (end == null || end.isBefore(item.date())) {
            trip.setNotes(item.detail());
            return trip;
        }
        trip.setEndsOn(end);
        trip.setDatesBasis(detail.group("basis"));
        trip.setDatesSource(trip.getDatesBasis() != null && trip.getDatesBasis().toLowerCase(Locale.UK).contains("calendar")
                ? DateSource.CALENDAR : DateSource.EMAIL);
        return trip;
    }

    private static LocalDate dayOf(String text) {
        try {
            return LocalDate.parse(text, DAY);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** What is not a list of trips stays in an area of its own, so that nothing is lost. */
    private void keepTheRest(CustomArea holidays) {
        List<Block> rest = holidays.getBlocks().stream().filter(block -> !(block instanceof ItemList)).toList();
        if (rest.isEmpty()) {
            return;
        }
        CustomArea notes = new CustomArea(holidays.getHousehold(), KEY_OF_THE_REST);
        notes.setName("Holiday notes");
        notes.setIcon(holidays.getIcon());
        notes.setPurpose(holidays.getPurpose());
        notes.setBlocks(rest);
        notes.setLastChange(holidays.getLastChange());
        areas.save(notes);
    }
}
