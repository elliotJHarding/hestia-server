package com.harding.hestia.entity.area;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** What a BREAKDOWN policy includes. A null part is not known. */
@Embeddable
public record BreakdownCover(
        @Column(name = "breakdown_roadside") Boolean roadside,
        /** Towing to a garage or home, anywhere in the country. */
        @Column(name = "breakdown_recovery") Boolean recovery,
        @Column(name = "breakdown_at_home") Boolean atHome,
        @Column(name = "breakdown_europe") Boolean europe) {
}
