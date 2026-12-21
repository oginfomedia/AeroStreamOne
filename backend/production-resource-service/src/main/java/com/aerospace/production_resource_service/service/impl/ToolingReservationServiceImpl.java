package com.aerospace.production_resource_service.service.impl;

import com.aerospace.production_resource_service.dto.ToolingReservationRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingReservationResponseDTO;
import com.aerospace.production_resource_service.entity.ReservationStatus;
import com.aerospace.production_resource_service.entity.Tooling;
import com.aerospace.production_resource_service.entity.ToolingReservation;
import com.aerospace.production_resource_service.entity.ToolingStatus;
import com.aerospace.production_resource_service.exception.ResourceNotFoundException;
import com.aerospace.production_resource_service.repository.ToolingRepository;
import com.aerospace.production_resource_service.repository.ToolingReservationRepository;
import com.aerospace.production_resource_service.service.ToolingReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ToolingReservationServiceImpl implements ToolingReservationService {

    private final ToolingRepository toolingRepository;
    private final ToolingReservationRepository reservationRepository;

    @Override
    @Transactional
    public ToolingReservationResponseDTO createReservation(ToolingReservationRequestDTO dto) {
        validateWindow(dto.getReservedFrom(), dto.getReservedTo());
        Tooling tooling = toolingRepository.findByIdForUpdate(dto.getToolingId())
                .orElseThrow(() -> new ResourceNotFoundException("Tooling not found with ID: " + dto.getToolingId()));
        if (tooling.getStatus() != ToolingStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " is not ACTIVE (current: " + tooling.getStatus() + ")");
        }
        rejectIfOverlapping(tooling.getId(), dto.getReservedFrom(), dto.getReservedTo(), 0L, tooling.getToolCode());

        ToolingReservation saved = reservationRepository.save(ToolingReservation.builder()
                .tooling(tooling)
                .reservedFrom(dto.getReservedFrom())
                .reservedTo(dto.getReservedTo())
                .productionOrderId(dto.getProductionOrderId())
                .createdBy(dto.getCreatedBy() != null && !dto.getCreatedBy().isBlank() ? dto.getCreatedBy() : "system")
                .status(ReservationStatus.ACTIVE)
                .build());
        log.info("Tooling reservation created — toolCode: {}, {} to {}",
                tooling.getToolCode(), saved.getReservedFrom(), saved.getReservedTo());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ToolingReservationResponseDTO updateReservation(Long id, ToolingReservationRequestDTO dto) {
        validateWindow(dto.getReservedFrom(), dto.getReservedTo());
        ToolingReservation reservation = findOrThrow(id);
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new IllegalStateException("Cannot modify a " + reservation.getStatus() + " reservation");
        }
        Tooling tooling = toolingRepository.findByIdForUpdate(dto.getToolingId())
                .orElseThrow(() -> new ResourceNotFoundException("Tooling not found with ID: " + dto.getToolingId()));
        if (tooling.getStatus() != ToolingStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " is not ACTIVE (current: " + tooling.getStatus() + ")");
        }
        rejectIfOverlapping(tooling.getId(), dto.getReservedFrom(), dto.getReservedTo(), reservation.getId(), tooling.getToolCode());

        reservation.setTooling(tooling);
        reservation.setReservedFrom(dto.getReservedFrom());
        reservation.setReservedTo(dto.getReservedTo());
        reservation.setProductionOrderId(dto.getProductionOrderId());
        ToolingReservation saved = reservationRepository.save(reservation);
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public ToolingReservationResponseDTO getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ToolingReservationResponseDTO> listReservations(Long toolingId, LocalDateTime from, LocalDateTime to,
                                                                Long productionOrderId, String status) {
        List<ToolingReservation> reservations = toolingId != null
                ? reservationRepository.findByToolingIdOrderByReservedFromAsc(toolingId)
                : reservationRepository.findAll();
        return reservations.stream()
                .filter(r -> productionOrderId == null || productionOrderId.equals(r.getProductionOrderId()))
                .filter(r -> status == null || r.getStatus().name().equals(status))
                .filter(r -> from == null || !r.getReservedTo().isBefore(from))
                .filter(r -> to == null || !r.getReservedFrom().isAfter(to))
                .map(this::toDTO)
                .toList();
    }

    @Override
    @Transactional
    public void cancelReservation(Long id) {
        ToolingReservation reservation = findOrThrow(id);
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Only ACTIVE reservations can be cancelled (current: " + reservation.getStatus() + ")");
        }
        reservation.setStatus(ReservationStatus.CANCELLED);
        reservationRepository.save(reservation);
        log.info("Tooling reservation cancelled — id: {}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public ToolingReservationResponseDTO checkActiveConflict(Long toolingId, Long excludeProductionOrderId) {
        List<ToolingReservation> conflicts = reservationRepository.findActiveConflict(
                toolingId, LocalDateTime.now(), excludeProductionOrderId);
        return conflicts.isEmpty() ? null : toDTO(conflicts.get(0));
    }

    private void validateWindow(LocalDateTime from, LocalDateTime to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new IllegalArgumentException("Reservation start must be before reservation end");
        }
        LocalDateTime now = LocalDateTime.now();
        if (to.isBefore(now) || from.isBefore(now.minusMinutes(5))) {
            throw new IllegalArgumentException("Reservation window cannot be in the past");
        }
    }

    private void rejectIfOverlapping(Long toolingId, LocalDateTime from, LocalDateTime to, Long excludeId, String toolCode) {
        List<ToolingReservation> conflicts = reservationRepository.findOverlapping(toolingId, from, to, excludeId);
        if (!conflicts.isEmpty()) {
            ToolingReservation c = conflicts.get(0);
            throw new IllegalStateException(
                    "Tool " + toolCode + " is already reserved " + c.getReservedFrom() + " to " + c.getReservedTo()
                            + " — overlaps with the requested window");
        }
    }

    private ToolingReservation findOrThrow(Long id) {
        return reservationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tooling reservation not found with ID: " + id));
    }

    private ToolingReservationResponseDTO toDTO(ToolingReservation r) {
        return ToolingReservationResponseDTO.builder()
                .id(r.getId())
                .toolingId(r.getTooling().getId())
                .toolCode(r.getTooling().getToolCode())
                .reservedFrom(r.getReservedFrom())
                .reservedTo(r.getReservedTo())
                .productionOrderId(r.getProductionOrderId())
                .createdBy(r.getCreatedBy())
                .status(r.getStatus().name())
                .version(r.getVersion())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }
}
