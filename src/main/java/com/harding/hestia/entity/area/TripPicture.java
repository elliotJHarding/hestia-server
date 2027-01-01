package com.harding.hestia.entity.area;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/** The agent's drawing of the place that a trip goes to, as a PNG with a clear background. */
@Entity
public class TripPicture {

    public static final int MAX_BYTES = 4_000_000;

    @Id
    private UUID tripId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "trip_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Trip trip;

    @Column(nullable = false, length = MAX_BYTES)
    private byte[] png;

    @Column(nullable = false)
    private Instant madeAt;

    protected TripPicture() {
    }

    public TripPicture(Trip trip) {
        this.trip = trip;
    }

    public UUID getTripId() { return tripId; }
    public byte[] getPng() { return png; }
    public Instant getMadeAt() { return madeAt; }

    public void replace(byte[] png, Instant madeAt) {
        this.png = png;
        this.madeAt = madeAt;
    }
}
