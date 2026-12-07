package com.aerospace.qa_service.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "fai_characteristic")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaiCharacteristic {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fai_record_id", nullable = false)
    private FaiRecord faiRecord;

    private Integer charNo; // drawing balloon 

    @Column(name = "balloon_location")
    private String balloonLocation; // Drawing zone / sheet (e.g. "Sheet 1 / Zone B4")

    @Column(name = "cmm_tool_used")
    private String cmmToolUsed;     // Calibrated gauge / CMM probe used for this dimension

    private String description;
    private String requirement;     // e.g. "150.00 +/- 0.05 mm"
    private String measuredResult;

    @Enumerated(EnumType.STRING)
    private CharacteristicResult result;

    @Column(length = 1000)
    private String remarks;
}
