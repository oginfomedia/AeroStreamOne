package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroQuote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroQuoteRepository extends JpaRepository<MroQuote, Long> {
    List<MroQuote> findAllByOrderByIdDesc();
}
