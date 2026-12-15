package com.aerospace.qa_service.repository;

import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.entity.FaiStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface FaiRecordRepository extends JpaRepository<FaiRecord, Long> {
    boolean existsByPartId(Long partId);
    boolean existsByPartIdAndPartRevisionIgnoreCase(Long partId, String partRevision);
    List<FaiRecord> findByPartIdOrderByCreatedAtDesc(Long partId);
    List<FaiRecord> findByStatusOrderByCreatedAtDesc(FaiStatus status);
        @Query("SELECT DISTINCT f FROM FaiRecord f LEFT JOIN f.characteristics c " +
           "WHERE f.status = com.aerospace.qa_service.entity.FaiStatus.COMPLETE " +
           "AND (UPPER(f.equipmentAssetTag) = UPPER(:assetTag) OR UPPER(c.cmmToolUsed) = UPPER(:assetTag)) " +
           "AND f.performedAt > :after ORDER BY f.performedAt DESC")
    List<FaiRecord> findImpactedFaisAfter(@Param("assetTag") String assetTag, @Param("after") LocalDateTime after);

    @Query("SELECT DISTINCT f FROM FaiRecord f LEFT JOIN f.characteristics c " +
           "WHERE f.status = com.aerospace.qa_service.entity.FaiStatus.COMPLETE " +
           "AND (UPPER(f.equipmentAssetTag) = UPPER(:assetTag) OR UPPER(c.cmmToolUsed) = UPPER(:assetTag)) " +
           "ORDER BY f.performedAt DESC")
    List<FaiRecord> findAllImpactedFais(@Param("assetTag") String assetTag);
    Optional<FaiRecord> findByFaiNumber(String faiNumber);
}
