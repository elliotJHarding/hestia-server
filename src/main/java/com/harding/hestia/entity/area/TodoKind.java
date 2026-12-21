package com.harding.hestia.entity.area;

/** What a todo is about. The app shows an icon for each kind. */
public enum TodoKind {
    /** A payment to make, for example a failed insurance payment. A PAYMENT todo on a policy or a bill marks it unpaid. */
    PAYMENT,
    /** A policy renews soon: compare prices, or check that it renewed. */
    RENEWAL,
    MOT,
    ROAD_TAX,
    SERVICE,
    /** A fault to fix, or an MOT failure. */
    REPAIR,
    /** A parking or traffic fine. */
    FINE,
    /** A road charge, for example Dart Charge, ULEZ or a Clean Air Zone. */
    ROAD_CHARGE,
    /** An open safety recall. */
    RECALL,
    /** An appliance's warranty ends soon: check it for faults first. */
    WARRANTY,
    /** The energy or water supplier asks for a meter reading. */
    METER_READING,
    OTHER
}
