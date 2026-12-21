package com.harding.hestia.entity.area;

/** What a bill is for. Insurance premiums and car costs are not bills: they live in Insurance and Cars. */
public enum BillKind {
    MORTGAGE, RENT, COUNCIL_TAX, ENERGY, WATER, BROADBAND, MOBILE, TV_LICENCE, SUBSCRIPTION, OTHER
}
