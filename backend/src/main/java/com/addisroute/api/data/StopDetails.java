package com.addisroute.api.data;

public record StopDetails(
        String stopId,
        String name,
        String nameEn,
        String nameAm,
        Double latitude,
        Double longitude,
        String stopType,
        String areaName,
        String sourceId
) {}
