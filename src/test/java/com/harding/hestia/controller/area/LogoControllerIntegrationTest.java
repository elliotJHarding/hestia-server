package com.harding.hestia.controller.area;

import com.harding.hestia.service.area.LogoService;
import com.harding.hestia.service.logo.LogoClient;
import com.harding.hestia.service.logo.WebsiteDomain;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The logos: which names need one, what the agent saves, and what members see. No test calls Google. */
class LogoControllerIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private LogoService logos;
    @MockitoBean
    private LogoClient logoClient;

    @Test
    void everyNameOnARowNeedsALogoUntilOneMatchesIt() throws Exception {
        created(alex, "/bills", Map.of("kind", "ENERGY", "name", "Energy", "provider", "Octopus Energy"));
        created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "provider", "Aviva"));
        created(alex, "/insurance-policies", Map.of("kind", "TRAVEL", "name", "Travel", "provider", "Aviva"));
        created(alex, "/vehicles", Map.of("name", "Golf", "finance", Map.of("lender", "Black Horse")));
        created(alex, "/house-items", Map.of("kind", "APPLIANCE", "name", "Washer", "detail", "Bosch WAN28281GB"));
        created(alex, "/house-items", Map.of("kind", "CONTACT", "name", "Plumber", "detail", "Pat Example"));
        assertThat(logos.namesWithoutLogo(household())).containsExactly("Aviva", "Black Horse", "Bosch WAN28281GB", "Octopus Energy");

        websiteHasLogo("bosch-home.co.uk", 128);
        websiteHasLogo("aviva.co.uk", 128);
        logos.save(household(), "Bosch", "www.bosch-home.co.uk");
        logos.save(household(), "aviva", "aviva.co.uk");

        assertThat(logos.namesWithoutLogo(household())).containsExactly("Black Horse", "Octopus Energy");
    }

    @Test
    void theHouseholdSeesALogoAndAnotherHouseholdDoesNot() throws Exception {
        websiteHasLogo("aviva.co.uk", 128);
        UUID aviva = logos.save(household(), "Aviva", "aviva.co.uk").id();

        getAs(sam, "/logos").andExpect(jsonPath("$[*].name").value(contains("Aviva")));
        getAs(sam, "/logos/" + aviva + "/image")
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));

        getAs(olly, "/logos").andExpect(jsonPath("$.length()").value(0));
        getAs(olly, "/logos/" + aviva + "/image").andExpect(status().isNotFound());
    }

    @Test
    void aSecondSaveReplacesTheLogo() throws Exception {
        websiteHasLogo("wrong.com", 128);
        websiteHasLogo("bt.com", 128);
        UUID first = logos.save(household(), "BT", "wrong.com").id();

        assertThat(logos.save(household(), "bt", "bt.com").id()).isEqualTo(first);

        getAs(alex, "/logos").andExpect(jsonPath("$[*].domain").value(contains("bt.com")));
    }

    @Test
    void aMissingOrBlurredLogoIsRefusedSoThatTheRowKeepsItsIcon() throws Exception {
        when(logoClient.logoOf(new WebsiteDomain("nologo.com"))).thenReturn(Optional.empty());
        websiteHasLogo("tiny.com", 16);

        assertThatThrownBy(() -> logos.save(household(), "No Logo", "nologo.com"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("Found no logo for nologo.com");
        assertThatThrownBy(() -> logos.save(household(), "Tiny", "tiny.com"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too small");

        getAs(alex, "/logos").andExpect(jsonPath("$.length()").value(0));
    }

    private UUID household() {
        return alex.getFamilyGroup().getUuid();
    }

    private void websiteHasLogo(String domain, int pixels) throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB), "png", png);
        when(logoClient.logoOf(new WebsiteDomain(domain))).thenReturn(Optional.of(png.toByteArray()));
    }
}
