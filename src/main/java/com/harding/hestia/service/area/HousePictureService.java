package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.HouseView;
import com.harding.hestia.entity.area.House;
import com.harding.hestia.entity.area.HousePicture;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.HouseLookRepository;
import com.harding.hestia.repository.HousePictureRepository;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mcp.AgentGuides;
import com.harding.hestia.service.maps.StreetViewClient;
import com.harding.hestia.service.maps.StreetViewClient.Panorama;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The drawing of the house. The agent gets the Street View photo of the address from here, draws the house in
 * OpenClaw with the house-picture guide, and the Hestia plugin sends the PNG back. Hestia asks for a drawing when a
 * member saves a new or changed address. It keeps no Street View image, only the panorama id and its month.
 */
@Service
public class HousePictureService {

    private static final Logger log = LoggerFactory.getLogger(HousePictureService.class);

    static final Duration MAX_DRAW_WAIT = Duration.ofMinutes(10);
    // ENGLISH, not UK: the UK short month for September is "Sept".
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final String STREET_VIEW = "Google Street View";

    private final HouseService houses;
    private final HousePictureRepository pictureRepository;
    private final HouseLookRepository lookRepository;
    private final StreetViewClient streetView;
    private final Households households;
    private final ChatService chatService;
    private final AgentGuides guides;

    public HousePictureService(HouseService houses, HousePictureRepository pictureRepository,
                               HouseLookRepository lookRepository, StreetViewClient streetView, Households households, ChatService chatService,
                               AgentGuides guides) {
        this.houses = houses;
        this.pictureRepository = pictureRepository;
        this.lookRepository = lookRepository;
        this.streetView = streetView;
        this.households = households;
        this.chatService = chatService;
        this.guides = guides;
    }

    /**
     * The Street View photo of the house, fetched each time and never stored. Hestia keeps the panorama, so that
     * the drawing can say which photo it came from.
     */
    public byte[] streetView(UUID householdId) {
        String location = locationOf(houses.get(householdId)
                .orElseThrow(() -> new ItemNotFoundException("The house has no address. Ask a member for it.")));
        Panorama panorama = streetView.panoramaAt(location)
                .orElseThrow(() -> new ItemNotFoundException("Google has no Street View photo of the house."));
        byte[] photo = streetView.photoAt(location);
        houses.seenOnStreetView(householdId, panorama.panoId(), panorama.date());
        return photo;
    }

    /**
     * Stores the agent's drawing, as Pictures makes it, with the Street View photo it came from. A look goes,
     * because it dresses up the old drawing.
     */
    @Transactional
    public void attach(UUID householdId, byte[] upload) {
        House house = houses.find(households.get(householdId));
        byte[] png = Pictures.pngOf(upload);
        HousePicture picture = pictureRepository.findById(house.getId()).orElseGet(() -> new HousePicture(house));
        picture.replace(png, Instant.now(), sourceOf(house));
        pictureRepository.save(picture);
        lookRepository.findById(house.getId()).ifPresent(lookRepository::delete);
        log.info("Agent attached a {} byte picture to the house of household {}", png.length, householdId);
    }

    @Transactional(readOnly = true)
    public Optional<HousePicture> pictureOf(UUID householdId) {
        return pictureRepository.findByHouseHousehold(households.get(householdId));
    }

    /** Asks the agent to draw the house, in a chat that the member sees. The house needs an address. */
    public ChatConversation draw(AppUser member, UUID householdId) {
        if (houses.get(householdId).map(HouseView::address).isEmpty()) {
            throw new IllegalArgumentException("Add the address first: Hestia draws the house from its Street View photo.");
        }
        return chatService.startTask(member, ChatTask.HOUSE_PICTURE, "Draw a picture of our house.",
                guides.forTask("House picture task: draw the household's house and attach the picture. Follow the "
                        + "house-picture guide.", "house-picture"),
                MAX_DRAW_WAIT);
    }

    /**
     * After a member's save: asks for a drawing when the address is new or changed. The house is already saved,
     * so a failed request does not fail the save: the member can ask again with Draw again.
     */
    public void drawIfChanged(AppUser member, UUID householdId, Optional<HouseView> before, HouseView after) {
        boolean moved = before.isEmpty()
                || !Objects.equals(before.get().address(), after.address())
                || !Objects.equals(before.get().postcode(), after.postcode());
        if (!moved || after.address() == null) {
            return;
        }
        try {
            draw(member, householdId);
        } catch (RuntimeException e) {
            log.warn("Could not ask the agent to draw the house of household {}", householdId, e);
        }
    }

    private static String locationOf(HouseView house) {
        if (house.address() == null) {
            throw new ItemNotFoundException("The house has no address. Ask a member for it.");
        }
        return house.postcode() == null ? house.address() : house.address() + ", " + house.postcode();
    }

    /** Like "Google Street View, Jul 2025". Null when the agent drew it from no Street View photo. */
    private static String sourceOf(House house) {
        if (house.getStreetViewPanoId() == null) {
            return null;
        }
        try {
            return house.getStreetViewDate() == null ? STREET_VIEW
                    : STREET_VIEW + ", " + MONTH.format(YearMonth.parse(house.getStreetViewDate()));
        } catch (DateTimeParseException e) {
            return STREET_VIEW;
        }
    }
}
