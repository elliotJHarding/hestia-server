package com.harding.hestia.entity.area;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The house dressed up, for example for Christmas: a second drawing that shows in place of the HousePicture until
 * its last day. The HousePicture never changes, so the house looks as before when the look ends. One for each house.
 */
@Entity
public class HouseLook {

    @Id
    private UUID houseId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "house_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private House house;

    /** Like "Christmas". The app shows it under the drawing. */
    @Column(nullable = false)
    private String name;

    /** The last day that the look shows. Null when it stays until a member takes it off. */
    private LocalDate lastDay;

    @Column(nullable = false, length = VehiclePicture.MAX_BYTES)
    private byte[] png;

    @Column(nullable = false)
    private Instant madeAt;

    protected HouseLook() {
    }

    public HouseLook(House house) {
        this.house = house;
    }

    public byte[] getPng() { return png; }

    public void replace(String name, LocalDate lastDay, byte[] png, Instant madeAt) {
        this.name = name;
        this.lastDay = lastDay;
        this.png = png;
        this.madeAt = madeAt;
    }
}
