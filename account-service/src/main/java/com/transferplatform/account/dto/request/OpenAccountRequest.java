package com.transferplatform.account.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record OpenAccountRequest(
        @NotNull @Pattern(regexp = "RUB|USD|EUR", message = "поддерживаются RUB, USD, EUR")
        String currency) {
}
