package com.transferplatform.account.controller;

import com.transferplatform.account.dto.request.DepositRequest;
import com.transferplatform.account.dto.request.OpenAccountRequest;
import com.transferplatform.account.dto.response.AccountResponse;
import com.transferplatform.account.dto.response.DepositResponse;
import com.transferplatform.account.entity.LedgerTransaction;
import com.transferplatform.account.mapper.AccountMapper;
import com.transferplatform.account.service.AccountService;
import com.transferplatform.account.service.DepositService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/accounts")
public class AccountController {
    private final AccountService accountService;
    private final DepositService depositService;
    private final AccountMapper mapper;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse open(@RequestHeader("X-User-Id") UUID userId,
                                @Valid @RequestBody OpenAccountRequest request) {
        return mapper.toResponse(accountService.open(userId, request.currency()));
    }

    @GetMapping("/{id}")
    public AccountResponse get(@RequestHeader("X-User-Id") UUID userId,
                               @PathVariable UUID id) {
        return mapper.toResponse(accountService.get(userId, id));
    }

    @GetMapping
    public List<AccountResponse> getAccounts(@RequestHeader("X-User-Id") UUID userId) {
        return mapper.toResponses(accountService.getAccounts(userId));
    }

    @PostMapping("/{id}/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public DepositResponse deposit(@RequestHeader("X-User-Id") UUID userId,
                                   @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 64) String idempotencyKey,
                                   @PathVariable UUID id,
                                   @Valid @RequestBody DepositRequest request) {
        LedgerTransaction tx = depositService.deposit(userId, id, request.amount(), idempotencyKey).transaction();
        return new DepositResponse(tx.getId(), id, tx.getCreatedAt());
    }
}
