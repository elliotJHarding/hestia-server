package com.harding.hestia.controller.area;

import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.dto.area.AreaDtos.HouseLookView;
import com.harding.hestia.repository.HouseLookRepository;
import com.harding.hestia.repository.HouseRepository;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.maps.StreetViewClient;
import com.harding.hestia.service.maps.StreetViewClient.Panorama;
import com.harding.hestia.service.maps.StreetViewUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The OpenClaw plugin's side of Hestia: guides for the prompt, the Street View photo of the house, and the car,
 * trip and house pictures that the agent draws.
 */
class AgentApiIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private AgentTokenService agentTokens;

    /** The tests roll back, so the agent is never called: they check the task that Hestia starts. */
    @MockitoSpyBean
    private ChatService chatService;

    /** No test calls Google. */
    @MockitoBean
    private StreetViewClient streetView;

    @Autowired
    private HouseRepository houses;

    @Autowired
    private HouseLookRepository looks;

    private String mainToken;

    @BeforeEach
    void setUp() {
        mainToken = agentTokens.issue(alex, AgentTokenClass.MAIN).secret();
    }

    @Test
    void theMainTokenReadsTheCoreGuideAndNoOtherTokenDoes() throws Exception {
        agentGet("/agent/guides/core")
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
    void aDrawingOfATripsPlaceShowsOnTheTrip() throws Exception {
        String lakes = created(alex, "/trips", Map.of("name", "The Lakes"));

        mockMvc.perform(put("/agent/trips/" + lakes + "/picture").header(HttpHeaders.AUTHORIZATION, "Bearer " + mainToken)
                .contentType(MediaType.IMAGE_PNG).content(png(1536, 1024))).andExpect(status().isNoContent());

        getAs(sam, "/trips").andExpect(jsonPath("$[0].pictureMadeAt").isNotEmpty());
        getAs(sam, "/trips/" + lakes + "/picture").andExpect(content().contentType(MediaType.IMAGE_PNG));
        getAs(olly, "/trips/" + lakes + "/picture").andExpect(status().isNotFound());
    }

    @Test
    void onlyATripWithAnotherPlaceAsksTheAgentForADrawing() throws Exception {
        String trip = created(alex, "/trips", Map.of("name", "Weekend away"));
        verify(chatService, never()).startTask(any(), eq(ChatTask.TRIP_PICTURE), any(), any(), any());

        putAs(alex, "/trips/" + trip, Map.of("name", "Weekend away", "place", "Whitby"));
        putAs(alex, "/trips/" + trip, Map.of("name", "Whitby weekend", "place", "Whitby"));

        verify(chatService, times(1)).startTask(any(), eq(ChatTask.TRIP_PICTURE), eq("Draw a picture of Whitby."),
                argThat(brief -> brief.contains(trip) && brief.contains("[Hestia guide: trip-picture]")), any());
    }

    @Test
    void addingACarWithAColourAsksTheAgentToDrawIt() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf", "year", 2019, "colour", "Blue"));

        verify(chatService).startTask(argThat(member -> member.getId().equals(alex.getId())), eq(ChatTask.CAR_PICTURE),
                eq("Draw a picture of my VW Golf."), argThat(brief -> brief.contains("draw the car with id " + golf)
                        && brief.contains("[Hestia guide: car-picture]")), any());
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

    // --- the house

    private static final Map<String, Object> HOME = Map.of("address", "12 Example Street, Exampletown", "postcode", "ZZ99 1AA");
    private static final byte[] PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    @Test
    void theAgentGetsTheStreetViewPhotoOfTheAddressAndTheDrawingNamesIt() throws Exception {
        putAs(alex, "/house", HOME);
        when(streetView.panoramaAt("12 Example Street, Exampletown, ZZ99 1AA"))
                .thenReturn(Optional.of(new Panorama("pano-1", "2025-07")));
        when(streetView.photoAt("12 Example Street, Exampletown, ZZ99 1AA")).thenReturn(PHOTO);

        agentGet("/agent/house/street-view")
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(PHOTO));
        agentPut("/agent/house/picture", png(800, 600)).andExpect(status().isNoContent());

        getAs(sam, "/house")
                .andExpect(jsonPath("$.pictureSource").value("Google Street View, Jul 2025"))
                .andExpect(jsonPath("$.pictureMadeAt").isNotEmpty());
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(getAs(sam, "/house/picture")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()));
        assertThat(picture.getWidth()).isEqualTo(640);
    }

    @Test
    void thereIsNoStreetViewPhotoWithNoAddressOrWhenGoogleHasNone() throws Exception {
        agentGet("/agent/house/street-view")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The house has no address. Ask a member for it."));
        putAs(alex, "/house", HOME);
        when(streetView.panoramaAt(any())).thenReturn(Optional.empty());

        agentGet("/agent/house/street-view")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Google has no Street View photo of the house."));
        verify(streetView, never()).photoAt(any());
    }

    @Test
    void streetViewThatHestiaCannotReachIsUnavailableAndTheHouseStillWorks() throws Exception {
        putAs(alex, "/house", HOME);
        when(streetView.panoramaAt(any())).thenThrow(new StreetViewUnavailableException("Street View is not set up."));

        agentGet("/agent/house/street-view")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Street View is not set up."));
        getAs(alex, "/house").andExpect(jsonPath("$.address").value("12 Example Street, Exampletown"));
    }

    @Test
    void aPictureNeedsAHouseAndTheHouseHasNoPictureUntilOneComes() throws Exception {
        agentPut("/agent/house/picture", png(100, 40)).andExpect(status().isNotFound());
        putAs(alex, "/house", HOME);

        getAs(alex, "/house/picture").andExpect(status().isNotFound());
        getAs(alex, "/house").andExpect(jsonPath("$.pictureSource").doesNotExist());
    }

    @Test
    void savingANewOrChangedAddressAsksTheAgentToDrawTheHouse() throws Exception {
        putAs(alex, "/house", HOME);
        putAs(sam, "/house", with(HOME, Map.of("stopcock", "Under the sink")));
        putAs(sam, "/house", with(HOME, Map.of("postcode", "ZZ99 1AB")));

        verify(chatService, times(2)).startTask(any(), eq(ChatTask.HOUSE_PICTURE), eq("Draw a picture of our house."),
                argThat(brief -> brief.contains("[Hestia guide: house-picture]")), any());
    }

    @Test
    void hestiaDrawsTheHouseOnlyWhenItKnowsTheAddress() throws Exception {
        putAs(alex, "/house", Map.of("councilTaxBand", "E"));

        postAs(alex, "/house/picture/draw", Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Add the address first: Hestia draws the house from its Street View photo."));
        verify(chatService, never()).startTask(any(), any(), any(), any(), any());
    }

    // --- the house's looks

    @Test
    void aLookShowsBesideTheHousesOwnDrawingUntilAMemberTakesItOff() throws Exception {
        drawnHouse();
        byte[] ownDrawing = agentGet("/agent/house/picture").andReturn().getResponse().getContentAsByteArray();
        LocalDate lastDay = LocalDate.now().plusDays(13);

        agentPut("/agent/house/look?name=Christmas&lastDay=" + lastDay, png(320, 160)).andExpect(status().isNoContent());

        getAs(sam, "/house")
                .andExpect(jsonPath("$.look.name").value("Christmas"))
                .andExpect(jsonPath("$.look.lastDay").value(lastDay.toString()))
                .andExpect(jsonPath("$.look.madeAt").isNotEmpty());
        getAs(sam, "/house/look/picture").andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        getAs(sam, "/house/picture").andExpect(content().bytes(ownDrawing));

        deleteAs(sam, "/house/look").andExpect(status().isNoContent());

        getAs(alex, "/house").andExpect(jsonPath("$.look").doesNotExist());
        getAs(alex, "/house/picture").andExpect(content().bytes(ownDrawing));
    }

    @Test
    void aLookEndsAfterItsLastDayAndOneWithNoLastDayStays() throws Exception {
        drawnHouse();
        agentPut("/agent/house/look?name=Christmas&lastDay=" + LocalDate.now().minusDays(2), png(320, 160))
                .andExpect(status().isBadRequest());
        agentPut("/agent/house/look?name=Pirates", png(320, 160)).andExpect(status().isNoContent());
        UUID house = houses.findByHousehold(alex.getFamilyGroup()).orElseThrow().getId();

        LocalDate farAway = LocalDate.now().plusYears(5);
        assertThat(looks.findShownOn(house, farAway)).get().returns("Pirates", HouseLookView::name);
        agentPut("/agent/house/look?name=Christmas&lastDay=" + LocalDate.now().plusDays(1), png(320, 160));
        assertThat(looks.findShownOn(house, LocalDate.now().plusDays(1))).get().returns("Christmas", HouseLookView::name);
        assertThat(looks.findShownOn(house, LocalDate.now().plusDays(2))).isEmpty();
    }

    @Test
    void aNewDrawingOfTheHouseTakesTheOldLookOff() throws Exception {
        drawnHouse();
        agentPut("/agent/house/look?name=Christmas", png(320, 160));

        agentPut("/agent/house/picture", png(800, 400)).andExpect(status().isNoContent());

        getAs(alex, "/house").andExpect(jsonPath("$.look").doesNotExist());
    }

    @Test
    void aMemberAsksForALookInTheirOwnWordsOnceTheHouseIsDrawn() throws Exception {
        putAs(alex, "/house", HOME);
        clearInvocations(chatService);
        postAs(alex, "/house/look/draw", Map.of("look", "Christmas"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The house has no drawing yet. Draw the house first."));
        verify(chatService, never()).startTask(any(), any(), any(), any(), any());
        agentPut("/agent/house/picture", png(800, 400));

        postAs(alex, "/house/look/draw", Map.of("look", "Christmas, with a snowman")).andExpect(status().isAccepted());

        verify(chatService).startTask(any(), eq(ChatTask.HOUSE_LOOK), eq("Dress up our house: Christmas, with a snowman"),
                argThat(brief -> brief.contains("[Hestia guide: house-look]")
                        && brief.endsWith("The member asks for: Christmas, with a snowman")), any());
    }

    private void drawnHouse() throws Exception {
        putAs(alex, "/house", HOME);
        agentPut("/agent/house/picture", png(640, 320)).andExpect(status().isNoContent());
    }

    private ResultActions attach(String vehicleId, byte[] picture) throws Exception {
        return agentPut("/agent/vehicles/" + vehicleId + "/picture", picture);
    }

    private ResultActions agentGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + mainToken));
    }

    private ResultActions agentPut(String url, byte[] picture) throws Exception {
        return mockMvc.perform(put(url)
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
