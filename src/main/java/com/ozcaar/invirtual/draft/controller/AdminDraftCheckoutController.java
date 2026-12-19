package com.ozcaar.invirtual.draft.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.common.exception.documentation.AdminDraftCheckoutApiDoc;
import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutAttemptReadDTO;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutOrderReadDTO;
import com.ozcaar.invirtual.draft.dto.update.AdminDraftCheckoutAbandonDTO;
import com.ozcaar.invirtual.draft.dto.update.AdminDraftCheckoutResolveDTO;
import com.ozcaar.invirtual.draft.service.AdminDraftCheckoutService;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/billing/draft-checkout")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Administración de Checkout", description = "Conciliación y resolución de compras de borradores.")
public class AdminDraftCheckoutController implements AdminDraftCheckoutApiDoc {

    private final AdminDraftCheckoutService checkoutService;

    @Override
    @GetMapping("/orders")
    public ResponseEntity<AdminDraftCheckoutOrderReadDTO.Page> orders(
            @RequestParam(name = "status", required = false) FulfillmentStatus status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.orders(status, page, size));
    }

    @Override
    @GetMapping("/attempts")
    public ResponseEntity<AdminDraftCheckoutAttemptReadDTO.Page> attempts(
            @RequestParam(name = "status", required = false) Status status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.attempts(status, page, size));
    }

    @Override
    @PostMapping("/sessions/{stripeSessionId}/reconcile")
    public ResponseEntity<AdminDraftCheckoutOrderReadDTO> reconcile(@PathVariable("stripeSessionId") String stripeSessionId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.reconcile(stripeSessionId));
    }

    @Override
    @PostMapping("/orders/{orderId}/resolve")
    public ResponseEntity<AdminDraftCheckoutOrderReadDTO> resolve(@PathVariable("orderId") UUID orderId,
            @Valid @RequestBody AdminDraftCheckoutResolveDTO request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.resolve(orderId, request));
    }

    @Override
    @PostMapping("/attempts/{attemptId}/abandon")
    public ResponseEntity<AdminDraftCheckoutAttemptReadDTO> abandon(@PathVariable("attemptId") UUID attemptId,
            @Valid @RequestBody AdminDraftCheckoutAbandonDTO request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkoutService.abandon(attemptId, request.reason()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> invalidParameter() {
        return ResponseEntity.badRequest().body(new ApiError(400, "BAD_REQUEST", "Un parámetro de la solicitud no es válido."));
    }
}
