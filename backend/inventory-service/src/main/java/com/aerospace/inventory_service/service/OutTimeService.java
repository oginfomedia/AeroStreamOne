package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.BatchOutTimeDTO;
import com.aerospace.inventory_service.dto.OutTimeActionRequestDTO;
import com.aerospace.inventory_service.dto.OutTimeRetestRequestDTO;
import com.aerospace.inventory_service.entity.Part;

import java.util.List;
import java.util.Map;

/**
 * Out-time (room-temperature exposure) tracking for freezer-stored materials such as
 * prepregs and adhesives: freezer check-out / check-in, accumulated exposure, and
 * QA re-test extensions.
 */
public interface OutTimeService {

    // Creates the out-time record (IN_FREEZER, 0 min) when an out-time-tracked batch is received.
    void initializeForBatch(Part part, String batchNumber);

    // Batch number -> current out-time snapshot (no logs), for list views.
    Map<String, BatchOutTimeDTO> getSnapshotMapForPart(Part part);

    boolean isOutTimeExpired(Part part, String batchNumber);

    // Throws IllegalStateException (Out-Time Hard Stop) when the batch has used up its out-time.
    void assertWithinOutTime(Part part, String batchNumber);

    List<BatchOutTimeDTO> listPartOutTimes(Long partId);

    BatchOutTimeDTO checkOut(Long partId, String batchNumber, OutTimeActionRequestDTO req);

    BatchOutTimeDTO checkIn(Long partId, String batchNumber, OutTimeActionRequestDTO req);

    BatchOutTimeDTO recordRetestExtension(Long partId, String batchNumber, OutTimeRetestRequestDTO req);
}
