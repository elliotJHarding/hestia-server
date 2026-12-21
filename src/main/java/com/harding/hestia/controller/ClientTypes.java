package com.harding.hestia.controller;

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

    /** How the client got a Google auth code. The redirect URI of the code exchange must match it. */
    public enum GoogleCodeFlow {
        /** A serverAuthCode from the native Google Sign-In SDK. */
        NATIVE(""),
        /** A code from the Google Identity Services popup in a browser. */
        WEB_POPUP("postmessage");

        private final String redirectUri;

        GoogleCodeFlow(String redirectUri) {
            this.redirectUri = redirectUri;
        }
    }

    /**
     * The redirect URI that a Google auth code was made with. The client names its flow, because the
     * Expo app on the web sends X-Client-Type mobile but gets its code from the web popup. With no
     * flow named (older apps), the client type decides.
     */
    public static String googleRedirectUri(HttpServletRequest request, GoogleCodeFlow flow) {
        if (flow != null) {
            return flow.redirectUri;
        }
        return isMobile(request) ? GoogleCodeFlow.NATIVE.redirectUri : GoogleCodeFlow.WEB_POPUP.redirectUri;
    }
}
