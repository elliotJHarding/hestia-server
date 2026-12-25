package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.House;
import com.harding.hestia.entity.area.HouseLook;
import com.harding.hestia.entity.area.HousePicture;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.HouseLookRepository;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Dresses the house up, for example for Christmas. The agent gets the house's own drawing from here, adds to it in
 * OpenClaw with the house-look guide, and the Hestia plugin sends the PNG back. The first drawing stays as it is.
 */
@Service
public class HouseLookService {

    private static final Logger log = LoggerFactory.getLogger(HouseLookService.class);

    private final HouseService houses;
    private final HousePictureService pictures;
    private final HouseLookRepository lookRepository;
    private final Households households;
    private final ChatService chatService;
    private final AgentGuides guides;

    public HouseLookService(HouseService houses, HousePictureService pictures, HouseLookRepository lookRepository,
                            Households households, ChatService chatService, AgentGuides guides) {
        this.houses = houses;
        this.pictures = pictures;
        this.lookRepository = lookRepository;
        this.households = households;
        this.chatService = chatService;
        this.guides = guides;
    }

    /** Asks the agent to dress the house as the member says, in a chat that the member sees. */
    public ChatConversation draw(AppUser member, UUID householdId, String wish) {
        String look = Fields.required("look", wish);
        drawingOf(householdId);
        return chatService.startTask(member, ChatTask.HOUSE_LOOK, "Dress up our house: " + look,
                guides.forTask("House look task: dress up the drawing of the household's house, and attach it as a look. "
                        + "Follow the house-look guide. The member asks for: " + look, "house-look"),
                HousePictureService.MAX_DRAW_WAIT);
    }

    /** The house's own drawing, which each look starts from. */
    @Transactional(readOnly = true)
    public byte[] drawingOf(UUID householdId) {
        return pictures.pictureOf(householdId).map(HousePicture::getPng)
                .orElseThrow(() -> new ItemNotFoundException("The house has no drawing yet. Draw the house first."));
    }

    /** Stores the agent's drawing as the look, in place of an older look. */
    @Transactional
    public void attach(UUID householdId, String name, LocalDate lastDay, byte[] upload) {
        String lookName = Fields.required("look", name);
        if (lastDay != null && lastDay.isBefore(LocalDate.now(EventTime.ZONE))) {
            throw new IllegalArgumentException("lastDay is in the past: " + lastDay + ".");
        }
        House house = houses.find(households.get(householdId));
        byte[] png = Pictures.pngOf(upload);
        HouseLook look = lookRepository.findById(house.getId()).orElseGet(() -> new HouseLook(house));
        look.replace(lookName, lastDay, png, Instant.now());
        lookRepository.save(look);
        log.info("Agent attached a {} byte look to the house of household {}", png.length, householdId);
    }

    @Transactional(readOnly = true)
    public Optional<byte[]> pictureOf(UUID householdId) {
        return lookRepository.findByHouseHousehold(households.get(householdId)).map(HouseLook::getPng);
    }

    /** The house shows its own drawing again. */
    @Transactional
    public void takeOff(UUID householdId) {
        lookRepository.findByHouseHousehold(households.get(householdId)).ifPresent(lookRepository::delete);
    }
}
