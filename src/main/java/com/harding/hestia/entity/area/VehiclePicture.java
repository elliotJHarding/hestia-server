package com.harding.hestia.entity.area;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/** The agent's drawing of a car, as a PNG with a clear background. */
@Entity
public class VehiclePicture {

    public static final int MAX_BYTES = 4_000_000;

    @Id
    private UUID vehicleId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "vehicle_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Vehicle vehicle;

    @Column(nullable = false, length = MAX_BYTES)
    private byte[] png;

    @Column(nullable = false)
    private Instant madeAt;

    protected VehiclePicture() {
    }

    public VehiclePicture(Vehicle vehicle) {
        this.vehicle = vehicle;
    }

    public UUID getVehicleId() { return vehicleId; }
    public byte[] getPng() { return png; }
    public Instant getMadeAt() { return madeAt; }

    public void replace(byte[] png, Instant madeAt) {
        this.png = png;
        this.madeAt = madeAt;
    }
}
