package com.harding.meals.service.area;

import com.harding.meals.dto.area.AreaDtos.VehicleView;
import com.harding.meals.entity.area.Vehicle;
import com.harding.meals.entity.area.VehiclePicture;
import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.chat.ChatTask;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.repository.VehiclePictureRepository;
import com.harding.meals.service.chat.ChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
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

    static final int MAX_UPLOAD_BYTES = 8_000_000;
    static final int MAX_WIDTH = 640;
    private static final Duration MAX_DRAW_WAIT = Duration.ofMinutes(10);

    private final VehicleService vehicles;
    private final VehiclePictureRepository pictureRepository;
    private final Households households;
    private final ChatService chatService;

    public VehiclePictureService(VehicleService vehicles, VehiclePictureRepository pictureRepository,
                                 Households households, ChatService chatService) {
        this.vehicles = vehicles;
        this.pictureRepository = pictureRepository;
        this.households = households;
        this.chatService = chatService;
    }

    /** Stores the agent's drawing, at most MAX_WIDTH pixels wide, as a PNG that keeps its clear background. */
    @Transactional
    public void attach(UUID householdId, UUID vehicleId, byte[] upload) {
        Vehicle vehicle = vehicles.find(households.get(householdId), vehicleId);
        byte[] png = pngOf(upload);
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
                ("Car picture task: draw the car with id %s and attach the picture. Read hestia__guide topic "
                        + "car-picture first, and follow it.").formatted(car.id()),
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

    private static byte[] pngOf(byte[] upload) {
        if (upload == null || upload.length == 0) {
            throw new IllegalArgumentException("The picture is empty.");
        }
        if (upload.length > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("The picture is larger than " + MAX_UPLOAD_BYTES + " bytes.");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(upload));
            if (image == null) {
                throw new IllegalArgumentException("The picture is not a PNG or JPEG image.");
            }
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(scaled(image), "png", png);
            return png.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the picture", e);
        }
    }

    private static BufferedImage scaled(BufferedImage image) {
        if (image.getWidth() <= MAX_WIDTH && image.getType() == BufferedImage.TYPE_INT_ARGB) {
            return image;
        }
        int width = Math.min(MAX_WIDTH, image.getWidth());
        int height = Math.max(1, Math.round(image.getHeight() * (width / (float) image.getWidth())));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(image.getScaledInstance(width, height, Image.SCALE_SMOOTH), 0, 0, null);
        graphics.dispose();
        return scaled;
    }
}
