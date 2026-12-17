package com.aerospace.inventory_service.dto;

import lombok.*;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchOutTimeDTO {
    private Long id;
    private Long partId;
    private String skuCode;
    private String partName;
    private String batchNumber;
    private String outTimeState;
    private LocalDateTime lastCheckedOutAt;
    private Integer accumulatedOutMinutes;
    private Integer currentSessionMinutes;
    private Integer totalOutMinutes;
    private Integer maxOutTimeMinutes;
    private Integer extendedOutMinutes;
    private Integer effectiveLimitMinutes;
    private Integer remainingOutMinutes;
    private boolean outTimeExpired;
    private String storageTempRange;
    private String retestedBy;
    private String retestCertRef;
    private List<OutTimeLogDTO> logs;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OutTimeLogDTO {
        private Long id;
        private String actionType;
        private Integer minutesDelta;
        private Integer totalAfterMinutes;
        private Integer remainingAfterMinutes;
        private String purposeOrRef;
        private String remarks;
        private String actorUsername;
        private LocalDateTime recordedAt;
    }
}