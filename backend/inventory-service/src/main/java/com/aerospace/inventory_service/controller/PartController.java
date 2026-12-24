package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.dto.PartRequestDTO;
import com.aerospace.inventory_service.dto.PartResponseDTO;
import com.aerospace.inventory_service.dto.IssueToProductionAllocatedRequest;
import com.aerospace.inventory_service.service.PartService;
import com.aerospace.inventory_service.service.TransactionService;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.entity.InventoryTransaction;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;           // FIX 1: was org.hibernate.query.Page
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import com.aerospace.inventory_service.dto.PartImportRowDTO;
import com.aerospace.inventory_service.dto.ImportResultDTO;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class PartController {

    private final PartService partService;
    private final TransactionService transactionService; 

    @Audited(action = "CREATE", entityType = "Part")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<PartResponseDTO>> create(@Valid @RequestBody PartRequestDTO dto) {
        PartResponseDTO response = partService.createPart(dto);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("SUCCESS", response));
    }

    @Audited(action = "UPDATE", entityType = "Part")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','MANAGER','ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<PartResponseDTO>> update(
            @PathVariable Long id, @Valid @RequestBody PartRequestDTO dto) {
        PartResponseDTO response = partService.updatePart(id, dto);
        return ResponseEntity.ok(new ApiResponse<>("UPDATED", response));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<PartResponseDTO>>> getAll() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", partService.getAllParts()));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<PartResponseDTO>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", partService.getById(id)));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/sku/{skuCode}")
    public ResponseEntity<ApiResponse<PartResponseDTO>> getBySkuCode(@PathVariable String skuCode) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", partService.getBySkuCode(skuCode)));
    }

    @PreAuthorize("hasAnyRole('STORE_KEEPER','MANAGER','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<String>> delete(@PathVariable Long id) {
        partService.deletePart(id);
        return ResponseEntity.ok(new ApiResponse<>("DELETED", "Part deactivated successfully"));
    }

    @Audited(action = "BULK_IMPORT", entityType = "Part")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','MANAGER','ADMIN')")
    @PostMapping("/import")
    public ResponseEntity<ApiResponse<ImportResultDTO>> importParts(@RequestBody List<PartImportRowDTO> rows) {
        return ResponseEntity.ok(new ApiResponse<>("IMPORT_COMPLETE", partService.importParts(rows)));
    }

    // ERP Step 1+2: Receive Stock & Auto-Generate GRN (F-36 GRN Form)
    // GRN-FR-001: the GRN number is always system-generated; any `grnNumber` passed here
    // is accepted for backward compatibility but ignored — see PartResponseDTO.grnNumber
    // in the response for the authoritative, system-assigned number.
    // Also called by sales-service's RMA "receive return" step (§18.11), forwarding the
    // logged-in warehouse/sales user's own JWT — hence the extra roles here.
    @PreAuthorize("hasAnyRole('STORE_KEEPER','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/inward-from-grn")
    public ResponseEntity<ApiResponse<PartResponseDTO>> inwardStock(
            @PathVariable Long id,
            @RequestParam int qty,
            // GRN-FR-004: accepted only for backward compatibility with older callers —
            // always ignored. The batch number is system-generated, see addStock.
            @RequestParam(required = false) String batchNumber,
            @RequestParam String location,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            LocalDateTime expiryDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            LocalDateTime manufacturedAt,
            // GRN traceability fields (F-36 GRN form)
            @RequestParam(required = false) String grnNumber,
            @RequestParam(required = false) String challanNumber,
            @RequestParam(required = false) String supplierName,
            @RequestParam(required = false) String transportName,
            @RequestParam(required = false) Integer inspectionQty,
            @RequestParam(required = false) String poNumber,
            @RequestParam(required = false) String heatLotNumber,
            @RequestParam(required = false) List<String> serialNumbers) {
        PartResponseDTO result = partService.addStock(id, qty, batchNumber, location, manufacturedAt, expiryDate,
                grnNumber, challanNumber, supplierName, transportName, inspectionQty, poNumber,
                heatLotNumber, serialNumbers);
        return ResponseEntity.ok(new ApiResponse<>(
                "STOCK_RECEIVED_" + result.getStatus(), result));
    }
    
    // ERP Step: Issue to Production
    // batchNumber is optional: omit it to auto-consume the oldest APPROVED batches
    // first (FIFO), splitting across as many batches as needed; pass it to pin the
    // issue to one specific batch instead (fails if that batch alone is short).
    @PreAuthorize("hasAnyRole('STORE_KEEPER','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/issue-to-production")
    public ResponseEntity<ApiResponse<PartResponseDTO>> issueMaterial(
            @PathVariable Long id,
            @RequestParam int qty,
            @RequestParam(required = false) String batchNumber,
            // Set when this issue is against a specific Work Order material line —
            // lets order-service/production-service update their own records for
            // this same issuance. Omit for ad-hoc issues not tied to any WO.
            @RequestParam(required = false) Long workOrderId,
            @RequestParam(required = false) String woNumber,
            @RequestParam(required = false) Long lineItemId) {
        return ResponseEntity.ok(new ApiResponse<>("MATERIAL_ISSUED_TO_PRODUCTION",
                partService.issueToProduction(id, qty, batchNumber, workOrderId, woNumber, lineItemId)));
    }

    // ERP Step: Issue to Production — explicit multi-batch allocation. The caller
    // (a picker form showing real batch availability) decides exactly which batches
    // and how much from each, instead of the server computing a FIFO split.
    @PreAuthorize("hasAnyRole('STORE_KEEPER','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/issue-to-production/allocated")
    public ResponseEntity<ApiResponse<PartResponseDTO>> issueMaterialAllocated(
            @PathVariable Long id,
            @RequestBody IssueToProductionAllocatedRequest request) {
        return ResponseEntity.ok(new ApiResponse<>("MATERIAL_ISSUED_TO_PRODUCTION",
                partService.issueToProductionWithAllocation(id, request.getAllocations(),
                        request.getWorkOrderId(), request.getWoNumber(), request.getLineItemId(),
                        request.getIssuedTo(), request.getIssuedBy())));
    }

    // Customer return (RMA) receipt — called only by sales-service. The batch is tagged
    // with the RMA ref, which is what allows its later release via /qa-decision.
    @PreAuthorize("hasAnyRole('SALES_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/inward-from-return")
    public ResponseEntity<ApiResponse<PartResponseDTO>> inwardCustomerReturn(
            @PathVariable Long id,
            @RequestParam int qty,
            @RequestParam String location,
            @RequestParam String rmaRef) {
        PartResponseDTO result = partService.receiveCustomerReturn(id, qty, location, rmaRef);
        return ResponseEntity.ok(new ApiResponse<>("STOCK_RECEIVED_" + result.getStatus(), result));
    }

    // ERP Step: QA Lifecycle
    // Also called by sales-service's RMA "inspect" step — a return's accept/reject
    // decision is the same skill as any other QA release, just a different trigger, so
    // this reuses QA_INSPECTOR rather than inventing a new role (SALES_MANAGER added
    // since §18.11 allows a sales manager to make this call too).
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','SALES_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/qa-decision")
    public ResponseEntity<ApiResponse<PartResponseDTO>> processQA(
            @PathVariable Long id,
            @RequestParam String batchNumber,
            @RequestParam String status,
            @RequestParam String remarks,
            Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("QA_STATUS_UPDATED",
                partService.processQADecision(id, batchNumber, status, remarks, rolesOf(authentication))));
    }

    private Set<String> rolesOf(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.startsWith("ROLE_") ? a.substring(5) : a)
                .collect(Collectors.toSet());
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<List<PartResponseDTO>>> search(@RequestParam String name) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", partService.searchByName(name)));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{id}/transactions")
    public ResponseEntity<ApiResponse<List<InventoryTransaction>>> getTransactionHistory(
            @PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                partService.getTransactionHistory(id)));
    }

    // Batch traceability — auditors
    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/transactions/batch/{batchNumber}")
    public ResponseEntity<ApiResponse<List<InventoryTransaction>>> getBatchHistory(
            @PathVariable String batchNumber) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                transactionService.getByBatchNumber(batchNumber))); // FIX 2: through service layer
    }

    // Paginated parts list
    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/paged")
    public ResponseEntity<ApiResponse<Page<PartResponseDTO>>> getPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                partService.getAllParts(PageRequest.of(page, size))));
    }

    //ERP Step: Stock reservation - locks APPROVED quantity into RESERVED so it can't be
    //issued elsewjere. releaseReservation is the reverse (eg. A cancelled work order)
    // Also called by sales-service's Sales Order allocation flow (§18.9), forwarding the
    // logged-in sales user's own JWT — hence SALES_EXECUTIVE/SALES_MANAGER on this role list.
    // WAREHOUSE_OPERATOR allocates sales orders (SalesOrderController.allocate / release-allocation forward its token here).
    @PreAuthorize("hasAnyRole('STORE_KEEPER','SALES_EXECUTIVE','SALES_MANAGER','WAREHOUSE_OPERATOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/reserve")
    public ResponseEntity<ApiResponse<String>> reserveStock(
            @PathVariable Long id,
            @RequestParam String batch,
            @RequestParam int quantity) {
        partService.reserveStock(id, batch, quantity);
        return ResponseEntity.ok(new ApiResponse<>("RESERVED", quantity + " units of batch " + batch + " reserved."));
    }

    // WAREHOUSE_OPERATOR allocates sales orders (SalesOrderController.allocate / release-allocation forward its token here).
    @PreAuthorize("hasAnyRole('STORE_KEEPER','SALES_EXECUTIVE','SALES_MANAGER','WAREHOUSE_OPERATOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/release-reservation")
    public ResponseEntity<ApiResponse<String>> releaseReservation(
            @PathVariable Long id,
            @RequestParam String batch,
            @RequestParam int quantity) {
        partService.releaseReservation(id, batch, quantity);
        return ResponseEntity.ok(new ApiResponse<>("RELEASED",
                quantity + " units of batch " + batch + " released back to APPROVED."));
    }

    // The physical goods actually leave the building — sales-service calls this the
    // moment a Sales Order dispatch is confirmed (§18.10). Permanently removes
    // previously-RESERVED stock, unlike reserve/release which only move it between buckets.
    @PreAuthorize("hasAnyRole('STORE_KEEPER','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/consume-reserved")
    public ResponseEntity<ApiResponse<String>> consumeReservedStock(
            @PathVariable Long id,
            @RequestParam String batch,
            @RequestParam int quantity) {
        partService.consumeReservedStock(id, batch, quantity);
        return ResponseEntity.ok(new ApiResponse<>("CONSUMED",
                quantity + " units of batch " + batch + " shipped and removed from stock."));
    }

     // ERP Step: Bin-to-bin transfer — same batch, same status bucket, different location.
    @PreAuthorize("hasAnyRole('STORE_KEEPER','MANAGER','ADMIN')")
    @PostMapping("/{id}/transfer")
    public ResponseEntity<ApiResponse<String>> transfer(
            @PathVariable Long id,
            @RequestParam String batch,
            @RequestParam String fromBin,
            @RequestParam String toBin,
            @RequestParam int qty) {
        partService.transferStock(id, batch, fromBin, toBin, qty);
        return ResponseEntity.ok(new ApiResponse<>("TRANSFERRED",
                qty + " units moved from " + fromBin + " to " + toBin + "."));
    }
}