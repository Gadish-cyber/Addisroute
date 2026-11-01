package com.addisroute.api.data;

public record NearbyStopSummary(
        String stopId,
        String name,
        String nameEn,
        String nameAm,
        String areaName,
        double distanceMeters
) {}
