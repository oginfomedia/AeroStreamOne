package com.aerospace.qa_service.service;

import com.aerospace.qa_service.dto.CalibrationRecordResponseDTO;
import com.aerospace.qa_service.dto.CalibrationRequestDTO;
import com.aerospace.qa_service.dto.EquipmentRequestDTO;
import com.aerospace.qa_service.dto.CalibrationUsabilityDTO;
import com.aerospace.qa_service.dto.EquipmentResponseDTO;
import com.aerospace.qa_service.dto.GageRrRequestDTO;
import com.aerospace.qa_service.dto.GageRrResponseDTO;
import com.aerospace.qa_service.dto.OutOfToleranceImpactDTO;

import java.util.List;

public interface CalibrationService {

    EquipmentResponseDTO registerEquipment(EquipmentRequestDTO dto);

    List<EquipmentResponseDTO> listEquipment(String status);

    EquipmentResponseDTO getEquipmentById(Long id);

    CalibrationRecordResponseDTO recordCalibration(Long equipmentId, CalibrationRequestDTO dto);

    List<CalibrationRecordResponseDTO> getHistory(Long equipmentId);

    // Due-soon + overdue list — used by the UI banner and the daily scheduler
    List<EquipmentResponseDTO> getDueList(int withinDays);

    // Throws IllegalStateException / IllegalArgumentException if gauge is missing,
    // OUT_OF_SERVICE, RETIRED, never calibrated, or overdue.
    void assertUsableForMeasurement(String assetTag);

    // Same rules as assertUsableForMeasurement, returned as a verdict instead of thrown.
    CalibrationUsabilityDTO checkUsability(String assetTag);

    OutOfToleranceImpactDTO getOutOfToleranceImpact(Long equipmentId);

    OutOfToleranceImpactDTO getOutOfToleranceImpactByAssetTag(String assetTag);

    GageRrResponseDTO recordGageRrStudy(Long equipmentId, GageRrRequestDTO dto, String conductedBy);

    List<GageRrResponseDTO> getGageRrStudies(Long equipmentId);
}
