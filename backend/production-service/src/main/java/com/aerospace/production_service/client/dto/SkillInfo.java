package com.aerospace.production_service.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SkillInfo {
    private Long id;
    private String name;
    private String description;
    private boolean certificationRequired;
    private boolean nadcapAccredited;
    private String nadcapProcessCode;
}
