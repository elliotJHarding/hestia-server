package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.UUID;

/** The household's home, for the House area. One for each household. */
@Entity
public class House {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "household_uuid", unique = true)
    private FamilyGroup household;

    /** One line, like "12 Example Street, Exampletown". */
    private String address;
    private String postcode;
    private String propertyType;
    private Integer bedrooms;
    private Integer floorAreaM2;
    @Enumerated(EnumType.STRING)
    private Tenure tenure;
    /** The household moved in. */
    private LocalDate since;
    private String councilTaxBand;
    private String council;
    /** The EPC letter, A to G. */
    private String energyRating;
    /** The EPC score, 1 to 100. */
    private Integer energyScore;
    private LocalDate energyValidUntil;
    private String heating;
    // Where things are, for the emergency screen.
    private String stopcock;
    private String fuseBox;
    private String gasMeter;
    private String electricityMeter;
    private String spareKey;
    @Column(length = 2000)
    private String notes;

    /**
     * The Street View panorama that the agent last drew the house from, and the month Google took it, as
     * Google gives it ("2025-07"). Hestia keeps no Street View image: Google's terms forbid it.
     */
    private String streetViewPanoId;
    private String streetViewDate;

    @Embedded
    private LastChange lastChange;

    protected House() {
    }

    public House(FamilyGroup household) {
        this.household = household;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPostcode() { return postcode; }
    public void setPostcode(String postcode) { this.postcode = postcode; }
    public String getPropertyType() { return propertyType; }
    public void setPropertyType(String propertyType) { this.propertyType = propertyType; }
    public Integer getBedrooms() { return bedrooms; }
    public void setBedrooms(Integer bedrooms) { this.bedrooms = bedrooms; }
    public Integer getFloorAreaM2() { return floorAreaM2; }
    public void setFloorAreaM2(Integer floorAreaM2) { this.floorAreaM2 = floorAreaM2; }
    public Tenure getTenure() { return tenure; }
    public void setTenure(Tenure tenure) { this.tenure = tenure; }
    public LocalDate getSince() { return since; }
    public void setSince(LocalDate since) { this.since = since; }
    public String getCouncilTaxBand() { return councilTaxBand; }
    public void setCouncilTaxBand(String councilTaxBand) { this.councilTaxBand = councilTaxBand; }
    public String getCouncil() { return council; }
    public void setCouncil(String council) { this.council = council; }
    public String getEnergyRating() { return energyRating; }
    public void setEnergyRating(String energyRating) { this.energyRating = energyRating; }
    public Integer getEnergyScore() { return energyScore; }
    public void setEnergyScore(Integer energyScore) { this.energyScore = energyScore; }
    public LocalDate getEnergyValidUntil() { return energyValidUntil; }
    public void setEnergyValidUntil(LocalDate energyValidUntil) { this.energyValidUntil = energyValidUntil; }
    public String getHeating() { return heating; }
    public void setHeating(String heating) { this.heating = heating; }
    public String getStopcock() { return stopcock; }
    public void setStopcock(String stopcock) { this.stopcock = stopcock; }
    public String getFuseBox() { return fuseBox; }
    public void setFuseBox(String fuseBox) { this.fuseBox = fuseBox; }
    public String getGasMeter() { return gasMeter; }
    public void setGasMeter(String gasMeter) { this.gasMeter = gasMeter; }
    public String getElectricityMeter() { return electricityMeter; }
    public void setElectricityMeter(String electricityMeter) { this.electricityMeter = electricityMeter; }
    public String getSpareKey() { return spareKey; }
    public void setSpareKey(String spareKey) { this.spareKey = spareKey; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getStreetViewPanoId() { return streetViewPanoId; }
    public String getStreetViewDate() { return streetViewDate; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }

    public void seenOnStreetView(String panoId, String date) {
        this.streetViewPanoId = panoId;
        this.streetViewDate = date;
    }
}
