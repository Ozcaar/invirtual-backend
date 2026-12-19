package com.ozcaar.invirtual.order.service;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

import com.ozcaar.invirtual.order.model.OrderModel;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;

public interface OrderRepository extends JpaRepository<OrderModel, UUID> {

    boolean existsByStripeSessionId(String stripeSessionId);

    Optional<OrderModel> findByStripeSessionId(String stripeSessionId);

    List<OrderModel> findAllByCheckoutAttempt_Id(UUID checkoutAttemptId);

    Slice<OrderModel> findByCheckoutAttemptIsNotNullAndFulfillmentStatusInOrderByCreatedAtAscIdAsc(
            Collection<FulfillmentStatus> statuses, Pageable page);

    boolean existsByCheckoutAttempt_Id(UUID checkoutAttemptId);
}
