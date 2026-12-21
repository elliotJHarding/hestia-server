package com.harding.hestia.controller.area;

import com.harding.hestia.service.area.HousePictureService;
import com.harding.hestia.service.area.VehiclePictureService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * For the household agent's OpenClaw plugin, with the main agent token: what MCP cannot do.
 * The plugin puts Hestia's core guide in each agent prompt, gets the Street View photo of the house, and sends the
 * car and house pictures that the agent draws.
 */
@RestController
@RequestMapping("/agent")
class AgentApiController {

    private final AgentGuides guides;
    private final VehiclePictureService pictures;
    private final HousePictureService housePictures;

    AgentApiController(AgentGuides guides, VehiclePictureService pictures, HousePictureService housePictures) {
        this.guides = guides;
        this.pictures = pictures;
        this.housePictures = housePictures;
    }

    @GetMapping(value = "/guides/{topic}", produces = "text/markdown;charset=UTF-8")
    String guide(@PathVariable String topic) {
        return AgentGuides.CORE.equals(topic) ? guides.core() : guides.guide(topic).text();
    }

    @PutMapping(value = "/vehicles/{id}/picture", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void attachPicture(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody byte[] picture) {
        pictures.attach(householdId, id, picture);
    }

    /** The reference photo for the house drawing. Hestia fetches it from Google each time, and does not store it. */
    @GetMapping(value = "/house/street-view", produces = MediaType.IMAGE_JPEG_VALUE)
    byte[] houseStreetView(@AuthenticationPrincipal UUID householdId) {
        return housePictures.streetView(householdId);
    }

    @PutMapping(value = "/house/picture", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void attachHousePicture(@AuthenticationPrincipal UUID householdId, @RequestBody byte[] picture) {
        housePictures.attach(householdId, picture);
    }
}
