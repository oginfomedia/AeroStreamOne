package com.aerospace.auth_service.repository;

import com.aerospace.auth_service.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByBadgeNumber(String badgeNumber);
    boolean existsByBadgeNumberAndIdNot(String badgeNumber, Long id);
    Optional<User> findByEmail(String email);
    Optional<User> findByResetToken(String resetToken);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    List<User> findBySupplierIdIn(List<Long> supplierIds);
}
