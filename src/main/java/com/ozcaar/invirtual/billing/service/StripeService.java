package com.ozcaar.invirtual.billing.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.service.DraftCheckoutFulfillmentService;
import com.ozcaar.invirtual.order.service.OrderService;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
@Service
public class StripeService {

    public static final String DRAFT_CHECKOUT_ATTEMPT_KEY = "draftCheckoutAttemptId";

    @Value("${stripe.webhook-secret}")
    private String endpointSecret;

    private final OrderService orderService;
    private final DraftCheckoutFulfillmentService draftCheckoutFulfillmentService;
    private final ObjectMapper mapper;

    // Validate payment and activate plan for user
    public void handleStripeWebhook(String payload, String sigHeader) {

        final Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, endpointSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Stripe signature verification failed: {}", e.getMessage());
            throw new GlobalBadRequestException("Firma de Stripe inválida.");
        } catch (Exception e) {
            log.warn("Stripe webhook error: {}", e.getMessage(), e);
            throw new GlobalBadRequestException("Webhook de Stripe inválido.");
        }

        if ("checkout.session.completed".equals(event.getType())) {
            var data = event.getDataObjectDeserializer();
            Session session = data.getObject().filter(Session.class::isInstance).map(Session.class::cast).orElse(null);
            if (session == null) {
                // Older event snapshots may use a different Stripe API version. The data is signed,
                // and the fulfillment service only uses these identifiers to fetch the current session.
                JsonNode snapshot = readSessionSnapshot(data.getRawJson());
                JsonNode metadata = snapshot.path("metadata");
                if (metadata.has(DRAFT_CHECKOUT_ATTEMPT_KEY)) {
                    draftCheckoutFulfillmentService.fulfill(snapshot.path("id").asText(null),
                            metadata.path(DRAFT_CHECKOUT_ATTEMPT_KEY).asText(null));
                    return;
                }
                throw new GlobalBadRequestException("Session nula.");
            }

            if (session.getMetadata() != null && session.getMetadata().containsKey(DRAFT_CHECKOUT_ATTEMPT_KEY)) {
                draftCheckoutFulfillmentService.fulfill(session.getId(), session.getMetadata().get(DRAFT_CHECKOUT_ATTEMPT_KEY));
                return;
            }

            if (!"paid".equals(session.getPaymentStatus())) {
                throw new GlobalBadRequestException("Pago no completado.");
            }

            if (session != null) {

                // String appUserId = session.getMetadata().get("app_user_id");

                String stripePriceId = session.getMetadata().get("stripePriceId");
                orderService.createOrderFromStripe(session, stripePriceId);
            }
        } else {
            // Ignore other event types for now
            // log.info("Evento de Stripe recibido pero no manejado: {}", event.getType());
        }
    }

    private JsonNode readSessionSnapshot(String rawJson) {
        try {
            JsonNode session = rawJson == null ? null : mapper.readTree(rawJson);
            if (session != null && session.isObject()) return session;
        } catch (JsonProcessingException ex) {
            log.warn("Stripe Checkout event did not contain a readable session snapshot");
        }
        throw new GlobalBadRequestException("Session nula.");
    }
}
