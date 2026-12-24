package com.transferplatform.account.controller;

import com.transferplatform.account.dto.request.OpenAccountRequest;
import com.transferplatform.account.dto.response.AccountResponse;
import com.transferplatform.account.mapper.AccountMapper;
import com.transferplatform.account.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/accounts")
public class AccountController {
    private final AccountService service;
    private final AccountMapper mapper;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse open(@RequestHeader("X-User-Id") UUID userId,
                                @Valid @RequestBody OpenAccountRequest request) {
        return mapper.toResponse(service.open(userId, request.currency()));
    }

    @GetMapping("/{id}")
    public AccountResponse get(@RequestHeader("X-User-Id") UUID userId,
                               @PathVariable UUID id) {
        return mapper.toResponse(service.get(userId, id));
    }

    @GetMapping
    public List<AccountResponse> getAccounts(@RequestHeader("X-User-Id") UUID userId) {
        return mapper.toResponses(service.getAccounts(userId));
    }
}
