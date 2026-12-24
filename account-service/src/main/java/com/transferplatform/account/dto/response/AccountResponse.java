package com.transferplatform.account.dto.response;

import com.transferplatform.account.entity.enums.AccountStatus;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, String currency, AccountStatus status, String balance, Instant createdAt) {
}
