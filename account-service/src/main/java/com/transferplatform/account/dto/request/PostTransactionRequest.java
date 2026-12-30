package com.transferplatform.account.dto.request;

import com.transferplatform.account.entity.enums.LedgerEntryDirection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PostTransactionRequest(@NotBlank @Size(max = 128) String reference,
                                     @Size(max = 255) String description,
                                     @NotEmpty List<@NotNull @Valid Line> lines) {
    public record Line(@NotNull UUID accountId,
                       @NotNull LedgerEntryDirection direction,
                       @NotNull @Positive @Digits(integer = 12, fraction = 4) BigDecimal amount) {
    }
}
