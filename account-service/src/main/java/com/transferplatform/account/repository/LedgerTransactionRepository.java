package com.transferplatform.account.repository;

import com.transferplatform.account.entity.LedgerTransaction;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    @EntityGraph(attributePaths = "entries")
    Optional<LedgerTransaction> findLedgerTransactionByReference(String reference);

    @EntityGraph(attributePaths = "entries")
    Optional<LedgerTransaction> findById(UUID id);

    boolean existsByReversalOf(UUID reversalOf);
}
