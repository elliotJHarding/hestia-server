package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A trip that somebody in the household goes on, for the Holidays area. */
@Entity
@Table(indexes = @Index(name = "idx_trip_household", columnList = "household_uuid"))
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(nullable = false)
    private String name;
    private LocalDate startsOn;
    /** The day of the return. Null when it is not known. */
    private LocalDate endsOn;
    /** Where both dates came from. */
    @Enumerated(EnumType.STRING)
    private DateSource datesSource;
    /** Why the dates are what they are, for example "Family calendar". */
    @Column(length = 200)
    private String datesBasis;
    /** A name that a map finds, like "Lakeside Lodges Keswick". Null until somebody knows it. */
    private String place;
    @Enumerated(EnumType.STRING)
    private DateSource placeSource;
    @Column(length = 200)
    private String placeBasis;
    private String address;
    /** Who goes, as the household writes it: "Alex and Sam". */
    private String who;
    @Column(length = 2000)
    private String notes;

    @Convert(converter = TripBookingsConverter.class)
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false)
    private List<TripBooking> bookings = new ArrayList<>();

    @Embedded
    private LastChange lastChange;

    protected Trip() {
    }

    public Trip(FamilyGroup household) {
        this.household = household;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDate getStartsOn() { return startsOn; }
    public void setStartsOn(LocalDate startsOn) { this.startsOn = startsOn; }
    public LocalDate getEndsOn() { return endsOn; }
    public void setEndsOn(LocalDate endsOn) { this.endsOn = endsOn; }
    public DateSource getDatesSource() { return datesSource; }
    public void setDatesSource(DateSource datesSource) { this.datesSource = datesSource; }
    public String getDatesBasis() { return datesBasis; }
    public void setDatesBasis(String datesBasis) { this.datesBasis = datesBasis; }
    public String getPlace() { return place; }
    public void setPlace(String place) { this.place = place; }
    public DateSource getPlaceSource() { return placeSource; }
    public void setPlaceSource(DateSource placeSource) { this.placeSource = placeSource; }
    public String getPlaceBasis() { return placeBasis; }
    public void setPlaceBasis(String placeBasis) { this.placeBasis = placeBasis; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getWho() { return who; }
    public void setWho(String who) { this.who = who; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public List<TripBooking> getBookings() { return bookings; }
    public void setBookings(List<TripBooking> bookings) { this.bookings = new ArrayList<>(bookings); }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
