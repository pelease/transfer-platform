package com.transferplatform.account.dto.request;

import jakarta.validation.constraints.*;

public record PostTransactionReversalRequest(@NotBlank @Size(max = 128) String reference,
                                             @Size(max = 255) String description) {
}
