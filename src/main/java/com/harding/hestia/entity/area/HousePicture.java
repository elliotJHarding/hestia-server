package com.harding.hestia.entity.area;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/** The agent's drawing of the house, as a PNG with a clear background, and the photo it was drawn from. */
@Entity
public class HousePicture {

    @Id
    private UUID houseId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "house_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private House house;

    @Column(nullable = false, length = VehiclePicture.MAX_BYTES)
    private byte[] png;

    @Column(nullable = false)
    private Instant madeAt;

    /** Like "Google Street View, Jul 2025". The app shows it under the drawing. */
    private String source;

    protected HousePicture() {
    }

    public HousePicture(House house) {
        this.house = house;
    }

    public UUID getHouseId() { return houseId; }
    public byte[] getPng() { return png; }
    public Instant getMadeAt() { return madeAt; }
    public String getSource() { return source; }

    public void replace(byte[] png, Instant madeAt, String source) {
        this.png = png;
        this.madeAt = madeAt;
        this.source = source;
    }
}
