package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.dto.area.AreaDtos.HouseView;
import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.entity.area.House;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.HouseLookRepository;
import com.harding.hestia.repository.HousePictureRepository;
import com.harding.hestia.repository.HousePictureRepository.PictureStamp;
import com.harding.hestia.repository.HouseRepository;
import com.harding.hestia.service.calendar.EventTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.*;

/** The House area: the household's home. Members and the agent write through here. */
@Service
public class HouseService {

    private static final Logger log = LoggerFactory.getLogger(HouseService.class);

    private final HouseRepository houseRepository;
    private final HousePictureRepository pictureRepository;
    private final HouseLookRepository lookRepository;
    private final Households households;

    public HouseService(HouseRepository houseRepository, HousePictureRepository pictureRepository,
                        HouseLookRepository lookRepository, Households households) {
        this.houseRepository = houseRepository;
        this.pictureRepository = pictureRepository;
        this.lookRepository = lookRepository;
        this.households = households;
    }

    /** Empty until a member or the agent saves the house. */
    @Transactional(readOnly = true)
    public Optional<HouseView> get(UUID householdId) {
        return houseRepository.findByHousehold(households.get(householdId)).map(this::view);
    }

    /**
     * A member's save replaces every field. The agent's save keeps the fields that it leaves out, and fills only
     * the fields that are empty. Why: the agent reads old emails, and a member knows the house better.
     */
    @Transactional
    public HouseView save(UUID householdId, HouseInput input, Actor actor) {
        FamilyGroup household = households.get(householdId);
        HouseInput given = required("house", input);
        Optional<House> stored = houseRepository.findByHousehold(household);
        House house = stored.orElseGet(() -> new House(household));
        apply(house, actor.isAgent() ? fillingOnlyWhatIsEmpty(given, house) : given);
        house.setLastChange(actor.changeNow());
        House saved = houseRepository.save(house);
        if (actor.isAgent()) {
            log.info("Agent saved the house of household {}", householdId);
        }
        return view(saved);
    }

    House find(FamilyGroup household) {
        return houseRepository.findByHousehold(household)
                .orElseThrow(() -> new ItemNotFoundException("The household has not saved its house."));
    }

    /** The Street View panorama that the agent draws the house from. */
    @Transactional
    public void seenOnStreetView(UUID householdId, String panoId, String date) {
        find(households.get(householdId)).seenOnStreetView(panoId, date);
    }

    private static HouseInput fillingOnlyWhatIsEmpty(HouseInput input, House kept) {
        return new HouseInput(
                orKept(kept.getAddress(), input.address()),
                orKept(kept.getPostcode(), input.postcode()),
                orKept(kept.getPropertyType(), input.propertyType()),
                orKept(kept.getBedrooms(), input.bedrooms()),
                orKept(kept.getFloorAreaM2(), input.floorAreaM2()),
                orKept(kept.getTenure(), input.tenure()),
                orKept(kept.getSince(), input.since()),
                orKept(kept.getCouncilTaxBand(), input.councilTaxBand()),
                orKept(kept.getCouncil(), input.council()),
                orKept(kept.getEnergyRating(), input.energyRating()),
                orKept(kept.getEnergyScore(), input.energyScore()),
                orKept(kept.getEnergyValidUntil(), input.energyValidUntil()),
                orKept(kept.getHeating(), input.heating()),
                orKept(kept.getStopcock(), input.stopcock()),
                orKept(kept.getFuseBox(), input.fuseBox()),
                orKept(kept.getGasMeter(), input.gasMeter()),
                orKept(kept.getElectricityMeter(), input.electricityMeter()),
                orKept(kept.getSpareKey(), input.spareKey()),
                orKept(kept.getNotes(), input.notes()));
    }

    private static void apply(House house, HouseInput input) {
        house.setAddress(optional("address", input.address()));
        house.setPostcode(postcodeOf(input.postcode()));
        house.setPropertyType(optional("propertyType", input.propertyType()));
        house.setBedrooms(between("bedrooms", input.bedrooms(), 0, 50));
        house.setFloorAreaM2(between("floorAreaM2", input.floorAreaM2(), 1, 10_000));
        house.setTenure(input.tenure());
        house.setSince(input.since());
        house.setCouncilTaxBand(letter("councilTaxBand", input.councilTaxBand(), 'A', 'I'));
        house.setCouncil(optional("council", input.council()));
        house.setEnergyRating(letter("energyRating", input.energyRating(), 'A', 'G'));
        house.setEnergyScore(between("energyScore", input.energyScore(), 1, 100));
        house.setEnergyValidUntil(input.energyValidUntil());
        house.setHeating(optional("heating", input.heating()));
        house.setStopcock(optional("stopcock", input.stopcock()));
        house.setFuseBox(optional("fuseBox", input.fuseBox()));
        house.setGasMeter(optional("gasMeter", input.gasMeter()));
        house.setElectricityMeter(optional("electricityMeter", input.electricityMeter()));
        house.setSpareKey(optional("spareKey", input.spareKey()));
        house.setNotes(optionalLong("notes", input.notes()));
    }

    private static String postcodeOf(String postcode) {
        String value = optional("postcode", postcode);
        return value == null ? null : value.toUpperCase(Locale.UK);
    }

    /** One capital letter from first to last: a council tax band or an EPC rating. */
    private static String letter(String field, String value, char first, char last) {
        String text = optional(field, value);
        if (text == null) {
            return null;
        }
        String letter = text.toUpperCase(Locale.ROOT);
        if (letter.length() != 1 || letter.charAt(0) < first || letter.charAt(0) > last) {
            throw new IllegalArgumentException("%s must be one letter from %s to %s, not '%s'."
                    .formatted(field, first, last, text));
        }
        return letter;
    }

    private HouseView view(House house) {
        Optional<PictureStamp> picture = pictureRepository.findStampByHouseId(house.getId());
        return new HouseView(house.getAddress(), house.getPostcode(), house.getPropertyType(), house.getBedrooms(),
                house.getFloorAreaM2(), house.getTenure(), house.getSince(), house.getCouncilTaxBand(),
                house.getCouncil(), house.getEnergyRating(), house.getEnergyScore(), house.getEnergyValidUntil(),
                house.getHeating(), house.getStopcock(), house.getFuseBox(), house.getGasMeter(),
                house.getElectricityMeter(), house.getSpareKey(), house.getNotes(),
                picture.map(PictureStamp::getMadeAt).orElse(null), picture.map(PictureStamp::getSource).orElse(null),
                lookRepository.findShownOn(house.getId(), LocalDate.now(EventTime.ZONE)).orElse(null),
                Source.of(house.getLastChange()));
    }
}
