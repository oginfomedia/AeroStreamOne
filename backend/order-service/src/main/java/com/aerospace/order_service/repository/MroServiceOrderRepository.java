package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroServiceOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroServiceOrderRepository extends JpaRepository<MroServiceOrder, Long> {
    List<MroServiceOrder> findAllByOrderByIdDesc();
    List<MroServiceOrder> findByOrderCategoryOrderByIdDesc(String orderCategory);
}
