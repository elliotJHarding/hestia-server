package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.dto.area.AreaDtos.NewArea;
import com.harding.hestia.entity.area.AreaIcon;
import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.Block.*;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.CustomAreaService;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.entity.user.ActiveCalendar;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import com.harding.hestia.repository.AccessTokenRepository;
import com.harding.hestia.repository.ActiveCalendarRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AreaControllerIntegrationTest extends AreaControllerTestBase {

    private static final LocalDate TODAY = LocalDate.now();

    @MockitoBean
    private CalendarGateway calendarGateway;

    @Autowired
    private CustomAreaService customAreas;
    @Autowired
    private AccessTokenRepository grants;
    @Autowired
    private ActiveCalendarRepository activeCalendars;

    @Test
    void upcomingDatesComeFromCarsInsuranceAndAgentMadeAreasInDateOrder() throws Exception {
        created(alex, "/vehicles", Map.of("name", "Golf", "motDue", TODAY.plusDays(25).toString(),
                "roadTaxDue", TODAY.plusDays(200).toString()));
        created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home insurance",
                "renewalDate", TODAY.plusDays(10).toString()));
        agentMakesPets(
                new Cards(null, "Animals", List.of(new Card("Biscuit", "Dog", List.of(
                        new CardField("Vaccination", null, TODAY.plusDays(5)),
                        new CardField("Vet", "Oak Vets", null))))),
                new Checklist(null, null, List.of(
                        new ChecklistItem(null, "Buy flea treatment", false, TODAY.plusDays(1)),
                        new ChecklistItem(null, "Already done", true, TODAY.plusDays(2)))),
                new ItemList(null, null, List.of(new ListItem("Last year's jab", null, TODAY.minusDays(3)))));

        getAs(sam, "/areas/upcoming?days=90")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title").value(contains(
                        "Buy flea treatment", "Biscuit: Vaccination", "Home insurance renewal", "Golf MOT")))
                .andExpect(jsonPath("$[1].area").value("pets"))
                .andExpect(jsonPath("$[1].areaName").value("Pets"))
                .andExpect(jsonPath("$[3].areaName").value("Cars"));
        getAs(olly, "/areas/upcoming").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/areas/upcoming?days=400").andExpect(status().isBadRequest());
    }

    @Test
    void membersSeeAnAgentMadeAreaWithItsBlocksInOrder() throws Exception {
        agentMakesPets(new Figures(null, null, List.of(new Figure("Monthly cost", "£38"))),
                new Notes(null, "Vet", "Oak Vets, 01234 567890"));

        getAs(alex, "/areas/custom")
                .andExpect(jsonPath("$[0].key").value("pets"))
                .andExpect(jsonPath("$[0].icon").value("paw"));
        getAs(alex, "/areas/custom/pets")
                .andExpect(jsonPath("$.purpose").value("Keep track of the pets."))
                .andExpect(jsonPath("$.blocks[*].type").value(contains("figures", "notes")))
                .andExpect(jsonPath("$.blocks[0].items[0].value").value("£38"))
                .andExpect(jsonPath("$.lastChange.by").value("agent"))
                .andExpect(jsonPath("$.lastChange.name").value("Hestia"));
        getAs(olly, "/areas/custom/pets").andExpect(status().isNotFound());
    }

    @Test
    void aMemberEditsNotesAndTicksAChecklistItem() throws Exception {
        JsonNode pets = agentMakesPets(new Notes(null, "Vet", "Oak Vets"),
                new Checklist(null, null, List.of(new ChecklistItem(null, "Flea treatment", false, null))));
        String notes = pets.at("/blocks/0/id").asText();
        String checklist = pets.at("/blocks/1/id").asText();
        String item = pets.at("/blocks/1/items/0/id").asText();

        putAs(sam, "/areas/custom/pets/blocks/%s/notes".formatted(notes), Map.of("text", "Elm Vets"))
                .andExpect(jsonPath("$.blocks[0].text").value("Elm Vets"));
        putAs(sam, "/areas/custom/pets/blocks/%s/items/%s/done".formatted(checklist, item), Map.of("done", true))
                .andExpect(jsonPath("$.blocks[1].items[0].done").value(true))
                .andExpect(jsonPath("$.lastChange.name").value("Sam"));

        putAs(sam, "/areas/custom/pets/blocks/%s/notes".formatted(checklist), Map.of("text", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Block %s is not a notes block.".formatted(checklist)));
        putAs(olly, "/areas/custom/pets/blocks/%s/notes".formatted(notes), Map.of("text", "x"))
                .andExpect(status().isNotFound());
    }

    @Test
    void aNewAreaLeadsWithWhatComesNextAndItsDatesComeUp() throws Exception {
        LocalDate start = TODAY.plusDays(10);
        agentMakesPets(
                new Lead(null, "Foundations start", null, start, null, "8:00", "Keep the drive clear.",
                        List.of(new Figure("Quote", "£38,000"))),
                new Stages(null, null, List.of(
                        new Stage("Plans approved", TODAY.minusDays(30), TODAY.minusDays(20), true),
                        new Stage("Foundations", start, TODAY.plusDays(21), false),
                        new Stage("Walls and roof", TODAY.plusDays(24), TODAY.plusDays(60), false))),
                new Rows(null, null, List.of(new RowItem("Kennels", "Drop off before 10:00", "Example Kennels", AreaIcon.PAW,
                        null, "£320", TODAY.plusDays(12), TODAY.plusDays(14), "01234 567890", null))));

        getAs(alex, "/areas/custom/pets")
                .andExpect(jsonPath("$.blocks[*].type").value(contains("lead", "stages", "rows")))
                .andExpect(jsonPath("$.blocks[0].figures[0].value").value("£38,000"))
                .andExpect(jsonPath("$.blocks[2].items[0].provider").value("Example Kennels"));
        getAs(alex, "/areas/upcoming?days=90")
                .andExpect(jsonPath("$[*].title").value(contains("Foundations", "Kennels", "Walls and roof")))
                .andExpect(jsonPath("$[0].endsOn").value(TODAY.plusDays(21).toString()));
    }

    @Test
    void anAreaShowsOnlyTodosAndPicturesOfItsOwnHousehold() throws Exception {
        UUID ollysTodo = UUID.fromString(created(olly, "/todos", Map.of("title", "Olly's own")));
        UUID samsTodo = UUID.fromString(created(sam, "/todos", Map.of("title", "Order flea treatment")));
        agentMakesPets(new Todos(null, null, List.of(samsTodo)));
        UUID photo = customAreas.savePicture(household(), "pets", new byte[]{1, 2, 3}).getId();

        setPetsBlocks(new Lead(null, "Booster jab", photo, null, null, null, null, null));

        getAs(sam, "/areas/pictures/" + photo).andExpect(status().isOk());
        getAs(olly, "/areas/pictures/" + photo).andExpect(status().isNotFound());
        assertThatThrownBy(() -> setPetsBlocks(new Todos(null, null, List.of(ollysTodo)))).hasMessageContaining("no todo");
        assertThatThrownBy(() -> setPetsBlocks(new Lead(null, "Jab", UUID.randomUUID(), null, null, null, null, null)))
                .hasMessageContaining("save_area_picture");
    }

    @Test
    void aMemberDeletesAnAgentMadeArea() throws Exception {
        agentMakesPets();

        deleteAs(olly, "/areas/custom/pets").andExpect(status().isNotFound());
        deleteAs(alex, "/areas/custom/pets").andExpect(status().isNoContent());

        getAs(alex, "/areas/custom").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theCalendarWeekMergesTheMembersCalendarsFromToday() throws Exception {
        EventDetails parentsEvening = new EventDetails("Parents evening", EventTime.hours(TODAY.atTime(18, 0), TODAY.atTime(19, 0)), null, null);
        memberCalendarHas(alex, parentsEvening);
        memberCalendarHas(sam, parentsEvening);

        getAs(alex, "/areas/calendar/week")
                .andExpect(jsonPath("$.from").value(TODAY.toString()))
                .andExpect(jsonPath("$.to").value(TODAY.plusDays(6).toString()))
                .andExpect(jsonPath("$.events.length()").value(1))
                .andExpect(jsonPath("$.events[0].members").value(contains("Alex", "Sam")));
    }

    @Test
    void aMemberWithNoHouseholdHasNoAreaData() throws Exception {
        AppUser loner = createTestUser(uniqueEmail("loner"), "Loner");

        getAs(loner, "/vehicles").andExpect(status().isConflict());
    }

    private UUID household() {
        return alex.getFamilyGroup().getUuid();
    }

    private void setPetsBlocks(Block... blocks) {
        customAreas.setBlocks(household(), "pets", List.of(blocks), Actor.AGENT);
    }

    private JsonNode agentMakesPets(Block... blocks) {
        return objectMapper.valueToTree(customAreas.create(household(),
                new NewArea("pets", "Pets", AreaIcon.PAW, "Keep track of the pets.", List.of(blocks)), Actor.AGENT));
    }

    /** The member chose their own calendar, and it holds the event. */
    private void memberCalendarHas(AppUser member, EventDetails event) throws Exception {
        String calendarId = member.getEmail();
        GoogleOauthToken grant = new GoogleOauthToken();
        grant.setId(member.getEmail());
        grants.save(grant);
        activeCalendars.save(new ActiveCalendar().user(member).calendarId(calendarId));
        given(calendarGateway.calendarsOf(argThat(user -> user != null && member.getId().equals(user.getId()))))
                .willReturn(List.of(new CalendarInfo(calendarId, calendarId, null, true, true, new CalendarGateway.Look(null, true))));
        given(calendarGateway.events(any(), eq(calendarId), any(), any()))
                .willReturn(List.of(new CalendarEvent(calendarId, "event", event, false, false, false, null, null)));
    }
}
