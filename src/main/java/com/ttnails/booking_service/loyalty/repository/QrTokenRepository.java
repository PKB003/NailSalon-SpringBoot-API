package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.QrToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface QrTokenRepository extends JpaRepository<QrToken, UUID> {

    Optional<QrToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM QrToken q WHERE q.tokenHash = :tokenHash")
    Optional<QrToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
