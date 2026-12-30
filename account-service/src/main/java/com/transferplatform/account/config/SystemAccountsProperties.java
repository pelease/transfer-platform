package com.transferplatform.account.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;
import java.util.UUID;

@ConfigurationProperties("system-accounts")
public record SystemAccountsProperties(Map<String, UUID> externalDeposits) {
}
