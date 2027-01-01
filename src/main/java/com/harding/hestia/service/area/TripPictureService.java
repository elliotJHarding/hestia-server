package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.TripView;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.area.TripPicture;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.TripPictureRepository;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The drawing of the place that each trip goes to. The agent draws it in OpenClaw with the trip-picture guide, and
 * the Hestia plugin sends the PNG here. Hestia asks for a drawing when a member gives a trip another place.
 */
@Service
public class TripPictureService {

    private static final Logger log = LoggerFactory.getLogger(TripPictureService.class);

    private static final Duration MAX_DRAW_WAIT = Duration.ofMinutes(10);

    private final TripService trips;
    private final TripPictureRepository pictureRepository;
    private final Households households;
    private final ChatService chatService;
    private final AgentGuides guides;

    public TripPictureService(TripService trips, TripPictureRepository pictureRepository, Households households,
                              ChatService chatService, AgentGuides guides) {
        this.trips = trips;
        this.pictureRepository = pictureRepository;
        this.households = households;
        this.chatService = chatService;
        this.guides = guides;
    }

    /** Stores the agent's drawing, as Pictures makes it. */
    @Transactional
    public void attach(UUID householdId, UUID tripId, byte[] upload) {
        Trip trip = trips.find(households.get(householdId), tripId);
        byte[] png = Pictures.pngOf(upload);
        TripPicture picture = pictureRepository.findById(trip.getId()).orElseGet(() -> new TripPicture(trip));
        picture.replace(png, Instant.now());
        pictureRepository.save(picture);
        log.info("Agent attached a {} byte picture to trip {} in household {}", png.length, tripId, householdId);
    }

    @Transactional(readOnly = true)
    public Optional<TripPicture> pictureOf(UUID householdId, UUID tripId) {
        Trip trip = trips.find(households.get(householdId), tripId);
        return pictureRepository.findById(trip.getId());
    }

    /** Asks the agent to draw the place, in a chat that the member sees. */
    public ChatConversation draw(AppUser member, UUID householdId, UUID tripId) {
        TripView trip = trips.get(householdId, tripId);
        if (trip.place() == null) {
            throw new IllegalArgumentException("Say where the trip goes first: Hestia draws the place.");
        }
        return chatService.startTask(member, ChatTask.TRIP_PICTURE, "Draw a picture of " + trip.place() + ".",
                guides.forTask("Trip picture task: draw the place of the trip with id %s and attach the picture. Follow the trip-picture guide."
                        .formatted(trip.id()), "trip-picture"),
                MAX_DRAW_WAIT);
    }

    /**
     * After a member's save: asks for a drawing when the trip goes to another place. The trip is already saved, so a
     * failed request does not fail the save: the member can ask again on the trip.
     */
    public void drawIfChanged(AppUser member, UUID householdId, TripView before, TripView after) {
        boolean samePlace = after.place() == null || before != null && after.place().equals(before.place());
        if (samePlace) {
            return;
        }
        try {
            draw(member, householdId, after.id());
        } catch (RuntimeException e) {
            log.warn("Could not ask the agent to draw trip {}", after.id(), e);
        }
    }
}
