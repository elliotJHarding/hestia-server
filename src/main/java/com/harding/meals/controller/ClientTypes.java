package com.harding.meals.controller;

import jakarta.servlet.http.HttpServletRequest;

/** Tells the native app from the web client. */
public final class ClientTypes {

    private ClientTypes() {
    }

    public static boolean isMobile(HttpServletRequest request) {
        if ("mobile".equalsIgnoreCase(request.getHeader("X-Client-Type"))) {
            return true;
        }
        String userAgent = request.getHeader("User-Agent");
        if (userAgent == null) {
            return false;
        }
        String ua = userAgent.toLowerCase();
        return ua.contains("android") || ua.contains("iphone") || ua.contains("ipad") || ua.contains("mobile");
    }

    /**
     * The redirect URI that a Google auth code from this client was made with: none for a native
     * serverAuthCode, "postmessage" for the web popup flow.
     */
    public static String googleRedirectUri(HttpServletRequest request) {
        return isMobile(request) ? "" : "postmessage";
    }
}
