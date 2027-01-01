package com.harding.hestia.entity.chat;

/** A task that the server gave the agent for a member, in a chat that the server started. */
public enum ChatTask {
    /** Fill the areas from the member's inbox. */
    DISCOVERY,
    /** Draw a car's picture and attach it to the car. */
    CAR_PICTURE,
    /** Draw the place that a trip goes to and attach the drawing to the trip. */
    TRIP_PICTURE,
    /** Draw the house from its Street View photo and attach it to the house. */
    HOUSE_PICTURE,
    /** Dress up the house's drawing for an occasion and attach it as a look. */
    HOUSE_LOOK,
    /** Work out what each of the household's calendars is for. */
    CALENDAR_LOOK
}
