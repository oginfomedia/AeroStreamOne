package com.aerospace.production_service.service;

import com.aerospace.production_service.dto.SchedulingDTOs.AutoScheduleRequestDTO;
import com.aerospace.production_service.dto.SchedulingDTOs.GanttScheduleResponseDTO;

import java.time.LocalDate;

public interface SchedulingService {
    GanttScheduleResponseDTO autoSchedule(AutoScheduleRequestDTO request, String actor);
    GanttScheduleResponseDTO getGanttSchedule(LocalDate from, LocalDate to);
    void clearOrderSchedule(Long orderId);
}
