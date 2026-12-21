package com.harding.hestia.entity.chat;

/** A task that the server gave the agent for a member, in a chat that the server started. */
public enum ChatTask {
    /** Fill the areas from the member's inbox. */
    DISCOVERY,
    /** Draw a car's picture and attach it to the car. */
    CAR_PICTURE,
    /** Draw the house from its Street View photo and attach it to the house. */
    HOUSE_PICTURE,
    /** Work out what each of the household's calendars is for. */
    CALENDAR_LOOK
}
