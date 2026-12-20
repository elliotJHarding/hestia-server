package com.harding.meals.controller.area;

import com.harding.meals.service.area.VehiclePictureService;
import com.harding.meals.service.mcp.AgentGuides;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * For the household agent's OpenClaw plugin, with the main agent token: what MCP cannot do.
 * The plugin puts Hestia's core guide in each agent prompt, and sends the car pictures that the agent draws.
 */
@RestController
@RequestMapping("/agent")
class AgentApiController {

    private final AgentGuides guides;
    private final VehiclePictureService pictures;

    AgentApiController(AgentGuides guides, VehiclePictureService pictures) {
        this.guides = guides;
        this.pictures = pictures;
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
}
