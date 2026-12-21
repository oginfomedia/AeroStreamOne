package com.aerospace.order_service.service;

import com.aerospace.order_service.dto.MroDTOs.*;

import java.util.List;

public interface MroAirworthinessService {

    // Fleet Registry & Check Due List
    List<AircraftResponse> listAircraft();
    AircraftResponse getAircraft(Long id);
    AircraftResponse registerAircraft(RegisterAircraftRequest request);
    AircraftResponse logFlightUtilization(Long aircraftId, FlightLogRequest request);
    AircraftResponse recordCheckCompleted(Long aircraftId, String checkType);

    // Installed Component Tree
    List<ComponentNodeDTO> getComponentTree(Long aircraftId);
    ComponentNodeDTO installComponent(Long aircraftId, InstallComponentRequest request);
    void removeComponent(Long componentId);

    // AD / SB Directives
    List<AdSbResponse> listAdSb(Long aircraftId);
    AdSbResponse addAdSb(Long aircraftId, AddAdSbRequest request);
    AdSbResponse complyAdSb(Long directiveId, ComplyAdSbRequest request, String username);

    // MEL / CDL Deferrals
    List<MelResponse> listMel(Long aircraftId);
    MelResponse addMel(Long aircraftId, AddMelRequest request);
    MelResponse clearMel(Long melId, String username);

    // Task Cards & Non-Routine Cards
    List<TaskCardResponse> listTaskCards(Long aircraftId, Long workOrderId);
    TaskCardResponse createTaskCard(CreateTaskCardRequest request, String username);
    TaskCardResponse customerApproveTaskCard(Long cardId, CustomerApprovalRequest request, String username);
    TaskCardResponse signOffTaskCard(Long cardId, SignOffTaskCardRequest request, String username);
}
