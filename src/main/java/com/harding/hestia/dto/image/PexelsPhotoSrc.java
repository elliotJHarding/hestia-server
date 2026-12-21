package com.harding.hestia.dto.image;

public record PexelsPhotoSrc(
    String original,
    String large2x,
    String large,
    String medium,
    String small,
    String portrait,
    String landscape,
    String tiny
) {}
