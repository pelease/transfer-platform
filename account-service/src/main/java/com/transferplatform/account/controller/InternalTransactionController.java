package com.transferplatform.account.controller;

import com.transferplatform.account.dto.PostingResult;
import com.transferplatform.account.dto.request.PostTransactionRequest;
import com.transferplatform.account.dto.request.PostTransactionReversalRequest;
import com.transferplatform.account.dto.response.TransactionResponse;
import com.transferplatform.account.mapper.LedgerTransactionMapper;
import com.transferplatform.account.service.LedgerTransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/transactions")
public class InternalTransactionController {
    private final LedgerTransactionService transactionService;
    private final LedgerTransactionMapper mapper;

    @PostMapping
    public ResponseEntity<TransactionResponse> post(@Valid @RequestBody PostTransactionRequest request) {
        PostingResult postingResult = transactionService.post(mapper.toCommand(request));
        HttpStatus httpStatus = postingResult.created() ? HttpStatus.CREATED : HttpStatus.OK;

        return ResponseEntity.status(httpStatus).body(mapper.toResponse(postingResult.transaction()));
    }

    @GetMapping("/{id}")
    public TransactionResponse getById(@PathVariable UUID id) {
        return mapper.toResponse(transactionService.getById(id));
    }

    @GetMapping
    public TransactionResponse getByReference(@RequestParam String reference) {
        return mapper.toResponse(transactionService.getByReference(reference));
    }

    @PostMapping("/{id}/reversal")
    public ResponseEntity<TransactionResponse> postReversal(@Valid @RequestBody PostTransactionReversalRequest request,
                                            @PathVariable UUID id) {
        PostingResult postingResult = transactionService.postReversal(id,request);
        HttpStatus httpStatus = postingResult.created() ? HttpStatus.CREATED : HttpStatus.OK;

        return ResponseEntity.status(httpStatus).body(mapper.toResponse(postingResult.transaction()));
    }
}
