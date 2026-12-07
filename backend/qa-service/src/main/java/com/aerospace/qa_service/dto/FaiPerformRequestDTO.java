package com.aerospace.qa_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class FaiPerformRequestDTO {
    private String batchNumber;
    private String partRevision;
    private String materialCertRef;
    private String inspectorName;
    private String inspectorUsername;   // server-set from JWT in FaiController; client value ignored
    private String equipmentAssetTag;
    // AS9102 Form 1 & Form 2 fields
    private String drawingNumber;
    private String parentAssemblyPartNo;
    private String faiType;
    private String poNumber;

    @NotBlank(message = "Reason for FAI is required (AS9102 Form 1)")
    private String faiReason;           // FaiReason enum name

    private String rawMaterialSpec;
    private String specialProcessRef;
    private String specialProcessCertRef;
    private String functionalTestRef;

    @NotBlank(message = "Remarks are mandatory for aerospace traceability")
    private String remarks;

    @NotNull(message = "Overall result is required")
    private String overallResult; // CONFORMING, NON_CONFORMING

    @NotEmpty(message = "At least one characteristic is required")
    private List<FaiCharacteristicDTO> characteristics;
}
