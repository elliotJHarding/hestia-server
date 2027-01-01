package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.LogoView;
import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.House;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.HouseItemKind;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.Block.RowItem;
import com.harding.hestia.entity.area.Block.Rows;
import com.harding.hestia.entity.area.Logo;
import com.harding.hestia.entity.area.TripBooking;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.BillRepository;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.HouseItemRepository;
import com.harding.hestia.repository.HouseRepository;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.LogoRepository;
import com.harding.hestia.repository.TripRepository;
import com.harding.hestia.repository.VehicleRepository;
import com.harding.hestia.service.logo.LogoClient;
import com.harding.hestia.service.logo.WebsiteDomain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.required;

/**
 * The logos on the area rows. The agent names an organisation and its website, and Hestia gets the logo. A row finds
 * its logo by the organisation's name, so no bill or policy holds one.
 */
@Service
public class LogoService {

    private static final Logger log = LoggerFactory.getLogger(LogoService.class);

    /** A smaller icon is blurred at the size of a row. */
    private static final int MIN_PIXELS = 32;

    private final LogoRepository logoRepository;
    private final BillRepository billRepository;
    private final InsurancePolicyRepository policyRepository;
    private final VehicleRepository vehicleRepository;
    private final HouseRepository houseRepository;
    private final HouseItemRepository houseItemRepository;
    private final TripRepository tripRepository;
    private final CustomAreaRepository areaRepository;
    private final Households households;
    private final LogoClient logoClient;

    public LogoService(LogoRepository logoRepository, BillRepository billRepository,
                       InsurancePolicyRepository policyRepository, VehicleRepository vehicleRepository,
                       HouseRepository houseRepository, HouseItemRepository houseItemRepository,
                       TripRepository tripRepository, CustomAreaRepository areaRepository,
                       Households households, LogoClient logoClient) {
        this.logoRepository = logoRepository;
        this.billRepository = billRepository;
        this.policyRepository = policyRepository;
        this.vehicleRepository = vehicleRepository;
        this.houseRepository = houseRepository;
        this.houseItemRepository = houseItemRepository;
        this.tripRepository = tripRepository;
        this.areaRepository = areaRepository;
        this.households = households;
        this.logoClient = logoClient;
    }

    @Transactional(readOnly = true)
    public List<LogoView> list(UUID householdId) {
        return logosOf(households.get(householdId)).stream().map(LogoService::view).toList();
    }

    @Transactional(readOnly = true)
    public byte[] png(UUID householdId, UUID id) {
        return logoRepository.findByIdAndHousehold(id, households.get(householdId))
                .orElseThrow(() -> new ItemNotFoundException("The household has no logo " + id + "."))
                .getPng();
    }

    /**
     * The names on the household's rows that no logo matches: the providers of bills, policies, bookings and rows in
     * agent-made areas, finance lenders, the council, and the make and model of each appliance.
     */
    @Transactional(readOnly = true)
    public List<String> namesWithoutLogo(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        List<Logo> logos = logosOf(household);
        return namesOnRows(household)
                .filter(name -> logos.stream().noneMatch(logo -> matches(logo.getName(), name)))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    /** Gets the organisation's logo from its website, and replaces the one that the household has for the name. */
    @Transactional
    public LogoView save(UUID householdId, String name, String website) {
        FamilyGroup household = households.get(householdId);
        String organisation = required("name", name);
        WebsiteDomain domain = WebsiteDomain.of(required("website", website));
        byte[] png = logoClient.logoOf(domain)
                .map(LogoService::usablePng)
                .orElseThrow(() -> noLogo(domain));

        Logo logo = logosOf(household).stream()
                .filter(known -> normalised(known.getName()).equals(normalised(organisation)))
                .findFirst()
                .orElseGet(() -> new Logo(household, organisation));
        logo.replace(domain.value(), png, Instant.now());
        log.info("Agent saved the logo of {} in household {}", domain.value(), householdId);
        return view(logoRepository.save(logo));
    }

    /**
     * A logo matches its own name, and a longer text that starts with it: "Bosch" matches "Bosch WAN28281GB".
     * The app has the same rule, in useLogo.
     */
    static boolean matches(String logoName, String text) {
        return (normalised(text) + " ").startsWith(normalised(logoName) + " ");
    }

    private static String normalised(String name) {
        return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private Stream<String> namesOnRows(FamilyGroup household) {
        return Stream.of(
                        billRepository.findAllByHousehold(household).stream().map(Bill::getProvider),
                        policyRepository.findAllByHousehold(household).stream().map(InsurancePolicy::getProvider),
                        vehicleRepository.findAllByHouseholdOrderByName(household).stream()
                                .map(Vehicle::getFinance)
                                .filter(Objects::nonNull)
                                .map(finance -> finance.lender()),
                        houseRepository.findByHousehold(household).stream().map(House::getCouncil),
                        houseItemRepository.findAllByHousehold(household).stream()
                                .filter(item -> item.getKind() == HouseItemKind.APPLIANCE)
                                .map(HouseItem::getDetail),
                        tripRepository.findAllByHousehold(household).stream()
                                .flatMap(trip -> trip.getBookings().stream())
                                .map(TripBooking::provider),
                        areaRepository.findAllByHouseholdOrderByName(household).stream()
                                .flatMap(area -> area.getBlocks().stream())
                                .filter(Rows.class::isInstance)
                                .flatMap(rows -> ((Rows) rows).items().stream())
                                .map(RowItem::provider))
                .flatMap(names -> names)
                .filter(Objects::nonNull);
    }

    private static byte[] usablePng(byte[] image) {
        BufferedImage icon = Pictures.read(image);
        if (Math.min(icon.getWidth(), icon.getHeight()) < MIN_PIXELS) {
            throw new IllegalArgumentException("The website's logo is too small to show. Leave this one without a logo.");
        }
        byte[] png = Pictures.pngOf(image);
        if (png.length > Logo.MAX_BYTES) {
            throw new IllegalArgumentException("The website's logo is too large. Leave this one without a logo.");
        }
        return png;
    }

    private static IllegalArgumentException noLogo(WebsiteDomain domain) {
        return new IllegalArgumentException("Found no logo for " + domain.value()
                + ". Check the website once, or leave this one without a logo.");
    }

    private List<Logo> logosOf(FamilyGroup household) {
        return logoRepository.findAllByHouseholdOrderByName(household);
    }

    private static LogoView view(Logo logo) {
        return new LogoView(logo.getId(), logo.getName(), logo.getDomain(), logo.getSavedAt());
    }
}
