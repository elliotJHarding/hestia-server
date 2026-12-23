package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.VehicleView;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.area.VehiclePicture;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.VehiclePictureRepository;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The drawing of each car. The agent draws it in OpenClaw with the car-picture guide, and the Hestia plugin
 * sends the PNG here. Hestia asks for a drawing when a member adds a car or changes its name, year or colour.
 */
@Service
public class VehiclePictureService {

    private static final Logger log = LoggerFactory.getLogger(VehiclePictureService.class);

    private static final Duration MAX_DRAW_WAIT = Duration.ofMinutes(10);

    private final VehicleService vehicles;
    private final VehiclePictureRepository pictureRepository;
    private final Households households;
    private final ChatService chatService;
    private final AgentGuides guides;

    public VehiclePictureService(VehicleService vehicles, VehiclePictureRepository pictureRepository,
                                 Households households, ChatService chatService, AgentGuides guides) {
        this.vehicles = vehicles;
        this.pictureRepository = pictureRepository;
        this.households = households;
        this.chatService = chatService;
        this.guides = guides;
    }

    /** Stores the agent's drawing, as Pictures makes it. */
    @Transactional
    public void attach(UUID householdId, UUID vehicleId, byte[] upload) {
        Vehicle vehicle = vehicles.find(households.get(householdId), vehicleId);
        byte[] png = Pictures.pngOf(upload);
        VehiclePicture picture = pictureRepository.findById(vehicle.getId()).orElseGet(() -> new VehiclePicture(vehicle));
        picture.replace(png, Instant.now());
        pictureRepository.save(picture);
        log.info("Agent attached a {} byte picture to vehicle {} in household {}", png.length, vehicleId, householdId);
    }

    @Transactional(readOnly = true)
    public Optional<VehiclePicture> pictureOf(UUID householdId, UUID vehicleId) {
        Vehicle vehicle = vehicles.find(households.get(householdId), vehicleId);
        return pictureRepository.findById(vehicle.getId());
    }

    /** Asks the agent to draw the car, in a chat that the member sees. The car needs a colour. */
    public ChatConversation draw(AppUser member, UUID householdId, UUID vehicleId) {
        VehicleView car = vehicles.get(householdId, vehicleId);
        if (car.colour() == null) {
            throw new IllegalArgumentException("Add the car's colour first: Hestia draws the car in its colour.");
        }
        return chatService.startTask(member, ChatTask.CAR_PICTURE, "Draw a picture of my " + car.name() + ".",
                guides.forTask("Car picture task: draw the car with id %s and attach the picture. Follow the car-picture guide."
                        .formatted(car.id()), "car-picture"),
                MAX_DRAW_WAIT);
    }

    /**
     * After a member's save: asks for a drawing when the car is new or looks different. The car is already
     * saved, so a failed request does not fail the save: the member can ask again with Draw again.
     */
    public void drawIfChanged(AppUser member, UUID householdId, VehicleView before, VehicleView after) {
        boolean looksDifferent = before == null
                || !Objects.equals(before.name(), after.name())
                || !Objects.equals(before.year(), after.year())
                || !Objects.equals(before.colour(), after.colour());
        if (!looksDifferent || after.colour() == null || after.soldOn() != null) {
            return;
        }
        try {
            draw(member, householdId, after.id());
        } catch (RuntimeException e) {
            log.warn("Could not ask the agent to draw vehicle {}", after.id(), e);
        }
    }
}
