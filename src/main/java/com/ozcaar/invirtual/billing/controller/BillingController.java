package com.ozcaar.invirtual.billing.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ozcaar.invirtual.billing.service.StripeCheckoutService;
import com.ozcaar.invirtual.common.exception.documentation.BillingApiDoc;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.plan.dto.create.CheckoutSessionCreateDTO;
import com.ozcaar.invirtual.plan.dto.read.CheckoutSessionReadDTO;
import com.stripe.model.checkout.Session;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@Tag(name = "Billing", description = "operaciones con facturación")
@RequestMapping("/api/billing")
public class BillingController implements BillingApiDoc {

    private final StripeCheckoutService stripeCheckoutService;

    @Value("${app.legacy-checkout.enabled:true}")
    private boolean legacyCheckoutEnabled;

    @Override
    @PostMapping("/checkout/session")
    public CheckoutSessionReadDTO createCheckoutSession(@AuthenticationPrincipal Jwt jwt,
            @RequestBody CheckoutSessionCreateDTO req) {
        if (!legacyCheckoutEnabled) {
            throw new DraftPublicationException(HttpStatus.GONE, "LEGACY_CHECKOUT_DISABLED",
                    "El Checkout anterior fue retirado. Inicia Checkout desde el borrador.");
        }
        String supabaseId = jwt.getSubject();
        Session session = stripeCheckoutService.createCheckoutSession(
                req.planCode(),
                req.currency(),
                req.promoCode(),
                supabaseId);

        return new CheckoutSessionReadDTO(session.getId(), session.getUrl());
    }

}
