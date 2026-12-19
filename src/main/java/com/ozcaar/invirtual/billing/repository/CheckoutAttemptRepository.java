package com.ozcaar.invirtual.billing.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;

public interface CheckoutAttemptRepository extends JpaRepository<CheckoutAttemptModel, UUID> {

    @Query(value = """
            SELECT *
            FROM checkout_attempt
            WHERE user_id = :userId AND status IN ('CREATING', 'OPEN', 'PAID_PENDING')
            """, nativeQuery = true)
    Optional<CheckoutAttemptModel> findPendingByUserId(@Param("userId") Integer userId);

    Optional<CheckoutAttemptModel> findByIdAndUser_UserId(UUID id, Integer userId);

    Optional<CheckoutAttemptModel> findByStripeSessionId(String stripeSessionId);

    Slice<CheckoutAttemptModel> findByStatusInOrderByCreatedAtAscIdAsc(Collection<Status> statuses, Pageable page);
}
