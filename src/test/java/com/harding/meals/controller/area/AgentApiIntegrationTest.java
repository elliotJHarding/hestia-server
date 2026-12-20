package com.harding.meals.controller.area;

import com.harding.meals.entity.agent.AgentTokenClass;
import com.harding.meals.entity.chat.ChatTask;
import com.harding.meals.service.chat.ChatService;
import com.harding.meals.service.agent.AgentTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The OpenClaw plugin's side of Hestia: guides for the prompt, and the car pictures that the agent draws. */
class AgentApiIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private AgentTokenService agentTokens;

    /** The tests roll back, so the agent is never called: they check the task that Hestia starts. */
    @MockitoSpyBean
    private ChatService chatService;

    private String mainToken;

    @BeforeEach
    void setUp() {
        mainToken = agentTokens.issue(alex, AgentTokenClass.MAIN).secret();
    }

    @Test
    void theMainTokenReadsTheCoreGuideAndNoOtherTokenDoes() throws Exception {
        mockMvc.perform(get("/agent/guides/core").header(HttpHeaders.AUTHORIZATION, "Bearer " + mainToken))
                .andExpect(status().isOk())
                .andExpect(content().string(startsWith("# Hestia")));
        String readerToken = agentTokens.issue(alex, AgentTokenClass.READER).secret();
        mockMvc.perform(get("/agent/guides/core").header(HttpHeaders.AUTHORIZATION, "Bearer " + readerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/agent/guides/core")).andExpect(status().isUnauthorized());
    }

    @Test
    void theAgentsPictureIsScaledKeepsItsClearBackgroundAndShowsOnTheCar() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));

        attach(golf, png(1983, 793)).andExpect(status().isNoContent());

        String madeAt = json(getAs(sam, "/vehicles")).at("/0/pictureMadeAt").asText();
        assertThat(madeAt).isNotBlank();
        byte[] served = getAs(sam, "/vehicles/" + golf + "/picture")
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(served));
        assertThat(picture.getWidth()).isEqualTo(640);
        assertThat(picture.getHeight()).isEqualTo(256);
        assertThat(picture.getColorModel().hasAlpha()).isTrue();
    }

    @Test
    void anUploadThatIsNotAPictureOrNotTheHouseholdsCarIsRefused() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String ollysCar = created(olly, "/vehicles", Map.of("name", "Fiesta"));

        attach(golf, "not a picture".getBytes()).andExpect(status().isBadRequest());
        attach(ollysCar, png(100, 40)).andExpect(status().isNotFound());
        getAs(olly, "/vehicles/" + ollysCar + "/picture").andExpect(status().isNotFound());
    }

    @Test
    void addingACarWithAColourAsksTheAgentToDrawIt() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf", "year", 2019, "colour", "Blue"));

        verify(chatService).startTask(argThat(member -> member.getId().equals(alex.getId())), eq(ChatTask.CAR_PICTURE),
                eq("Draw a picture of my VW Golf."), argThat(brief -> brief.contains("draw the car with id " + golf)
                        && brief.contains("Read hestia__guide topic car-picture first")), any());
    }

    @Test
    void aCarIsSavedWhenHestiaCannotAskForItsDrawing() throws Exception {
        doThrow(new IllegalStateException("no agent")).when(chatService).startTask(any(), any(), any(), any(), any());

        created(alex, "/vehicles", Map.of("name", "VW Golf", "colour", "Blue"));

        getAs(alex, "/vehicles").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void hestiaDrawsACarOnlyWhenItKnowsTheColour() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));

        postAs(alex, "/vehicles/" + golf + "/picture/draw", Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Add the car's colour first: Hestia draws the car in its colour."));
        verify(chatService, never()).startTask(any(), any(), any(), any(), any());
    }

    private ResultActions attach(String vehicleId, byte[] picture) throws Exception {
        return mockMvc.perform(put("/agent/vehicles/" + vehicleId + "/picture")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + mainToken)
                .contentType(MediaType.IMAGE_PNG)
                .content(picture));
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", png);
        return png.toByteArray();
    }
}
