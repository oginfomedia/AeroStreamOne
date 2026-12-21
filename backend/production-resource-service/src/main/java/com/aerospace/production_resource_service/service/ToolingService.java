package com.aerospace.production_resource_service.service;

import com.aerospace.production_resource_service.dto.ToolingLifeLogResponseDTO;
import com.aerospace.production_resource_service.dto.ToolingRegrindRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingResponseDTO;

import java.util.List;

public interface ToolingService {
    ToolingResponseDTO registerTooling(ToolingRequestDTO dto);
    ToolingResponseDTO updateTooling(Long id, ToolingRequestDTO dto);
    List<ToolingResponseDTO> listTooling(String status, String toolingType);
    ToolingResponseDTO getToolingById(Long id);
    void deleteTooling(Long id);
    ToolingResponseDTO occupyTooling(Long id, Long stageLogId);
    default ToolingResponseDTO releaseTooling(Long id) {
        return releaseTooling(id, null);
    }
    ToolingResponseDTO releaseTooling(Long id, Integer shotsUsed);
    ToolingResponseDTO forceReleaseTooling(Long id, String performedBy);
    ToolingResponseDTO regrindTooling(Long id, ToolingRegrindRequestDTO dto);
    List<ToolingLifeLogResponseDTO> getLifeLogs(Long id);
}
