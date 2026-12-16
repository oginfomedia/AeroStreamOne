package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.ControlledDocumentResponseDTO;
import com.aerospace.inventory_service.entity.ControlledDocument;
import com.aerospace.inventory_service.security.CurrentUser;
import com.aerospace.inventory_service.service.ControlledDocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/documents")
@RequiredArgsConstructor
public class ControlledDocumentController {

    private final ControlledDocumentService documentService;

    @Audited(action = "UPLOAD_DOC", entityType = "ControlledDocument")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','STORE_KEEPER','MANAGER','ADMIN')")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ControlledDocumentResponseDTO>> upload(
            @RequestParam Long partId,
            @RequestParam(required = false) String partRevision,
            @RequestParam String docType,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String docRevision,
            @RequestParam("file") MultipartFile file,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("UPLOADED",
                        documentService.upload(partId, partRevision, docType, title, docRevision, file, CurrentUser.signer(auth))));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/part/{partId}")
    public ResponseEntity<ApiResponse<List<ControlledDocumentResponseDTO>>> listByPart(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", documentService.listByPart(partId)));
    }

    // Everything waiting for release, for the people allowed to release it.
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @GetMapping("/pending-release")
    public ResponseEntity<ApiResponse<List<ControlledDocumentResponseDTO>>> pendingRelease() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", documentService.listPendingRelease()));
    }

    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @GetMapping("/pending-release/count")
    public ResponseEntity<ApiResponse<Long>> pendingReleaseCount() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", documentService.countPendingRelease()));
    }

    @Audited(action = "RELEASE_DOC", entityType = "ControlledDocument")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{docId}/release")
    public ResponseEntity<ApiResponse<ControlledDocumentResponseDTO>> release(
            @PathVariable Long docId, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("RELEASED",
                documentService.release(docId, CurrentUser.signer(auth))));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{docId}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long docId) {
        ControlledDocument doc = documentService.getForDownload(docId);
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        if (doc.getContentType() != null && !doc.getContentType().isBlank()) {
            try { mt = MediaType.parseMediaType(doc.getContentType()); } catch (Exception ignored) {}
        }
        return ResponseEntity.ok()
                .contentType(mt)
                // RFC 6266 encoding: quotes / non-ASCII in the stored name can't break or inject into the header.
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(doc.getFileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Document-SHA256", doc.getSha256Checksum())
                .body(doc.getFileData());
    }

    @Audited(action = "DELETE_DOC", entityType = "ControlledDocument")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @DeleteMapping("/{docId}")
    public ResponseEntity<ApiResponse<String>> deleteDraft(@PathVariable Long docId) {
        documentService.deleteDraft(docId);
        return ResponseEntity.ok(new ApiResponse<>("DELETED", "Draft document removed"));
    }
}