package com.aerospace.production_resource_service.service;

import com.aerospace.production_resource_service.dto.ToolingReservationRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingReservationResponseDTO;

import java.time.LocalDateTime;
import java.util.List;

public interface ToolingReservationService {
    ToolingReservationResponseDTO createReservation(ToolingReservationRequestDTO dto);
    ToolingReservationResponseDTO updateReservation(Long id, ToolingReservationRequestDTO dto);
    ToolingReservationResponseDTO getById(Long id);
    List<ToolingReservationResponseDTO> listReservations(Long toolingId, LocalDateTime from, LocalDateTime to,
                                                         Long productionOrderId, String status);
    void cancelReservation(Long id);
    ToolingReservationResponseDTO checkActiveConflict(Long toolingId, Long excludeProductionOrderId);
}
