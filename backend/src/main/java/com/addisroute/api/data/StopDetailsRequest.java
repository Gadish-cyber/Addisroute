package com.addisroute.api.data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record StopDetailsRequest(
        @NotEmpty @Size(max = 150) List<@NotBlank @Size(max = 120) String> stopIds
) {}
