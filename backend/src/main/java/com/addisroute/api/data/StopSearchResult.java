package com.addisroute.api.data;

import java.util.List;

public record StopSearchResult(
        String stopId,
        String name,
        String nameEn,
        String nameAm,
        String areaName,
        List<String> routeLabels
) {}
