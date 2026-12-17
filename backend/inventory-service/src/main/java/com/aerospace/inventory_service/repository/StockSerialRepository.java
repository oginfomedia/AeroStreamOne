package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.SerialStatus;
import com.aerospace.inventory_service.entity.StockSerial;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StockSerialRepository extends JpaRepository<StockSerial, Long> {

    boolean existsByPartIdAndSerialNumberIgnoreCase(Long partId, String serialNumber);

    List<StockSerial> findByPartIdOrderByIdDesc(Long partId);

    List<StockSerial> findByPartIdAndStatusOrderByIdAsc(Long partId, SerialStatus status);

    List<StockSerial> findByPartIdAndBatchNumberAndStatusOrderByIdAsc(
            Long partId, String batchNumber, SerialStatus status);

    Optional<StockSerial> findByPartIdAndSerialNumberIgnoreCase(Long partId, String serialNumber);

    List<StockSerial> findBySerialNumberIgnoreCaseOrderByIdDesc(String serialNumber);

    List<StockSerial> findByPartIdAndBatchNumberAndLocationAndStatusOrderByIdAsc(
            Long partId, String batchNumber, String location, SerialStatus status);
}