package com.transferplatform.account.dto.response;

import java.time.Instant;
import java.util.UUID;

public record DepositResponse(UUID transactionId, UUID accountId, Instant createdAt) {
}
