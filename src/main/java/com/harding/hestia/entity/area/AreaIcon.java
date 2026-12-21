package com.harding.hestia.entity.area;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The icons that an agent-made area can use. The app has a drawing for each. */
public enum AreaIcon {
    @JsonProperty("home") HOME,
    @JsonProperty("paw") PAW,
    @JsonProperty("heart") HEART,
    @JsonProperty("wrench") WRENCH,
    @JsonProperty("leaf") LEAF,
    @JsonProperty("star") STAR,
    @JsonProperty("book") BOOK,
    @JsonProperty("money") MONEY,
    @JsonProperty("gift") GIFT,
    @JsonProperty("briefcase") BRIEFCASE,
    @JsonProperty("plane") PLANE,
    @JsonProperty("box") BOX
}
