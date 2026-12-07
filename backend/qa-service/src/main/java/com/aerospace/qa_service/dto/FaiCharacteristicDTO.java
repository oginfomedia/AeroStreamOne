package com.aerospace.qa_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor 
@AllArgsConstructor 
@Data
@Builder
public class FaiCharacteristicDTO {
    private Integer charNo;
    private String balloonLocation;
    private String cmmToolUsed;
    private String description;
    private String requirement;
    private String measuredResult;
    private String result; // PASS, FAIL
    private String remarks;
}
