package com.yugo.routing.dto.response;

/**
 * A place suggestion or resolved point. Search results may have null lat/lon
 * (Baato returns those from a follow-up /resolve call); resolve/reverse always have them.
 */
public record PlaceDTO(Long placeId, String name, String address, Double lat, Double lon) {}
