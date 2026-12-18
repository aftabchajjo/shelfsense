package com.expirytrack.repo;

import com.expirytrack.model.StockEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

public interface StockEventRepository extends JpaRepository<StockEvent, Long> {
    List<StockEvent> findByUserIdOrderByEventDateDescIdDesc(Long userId);

    @Transactional
    void deleteByItemId(Long itemId);      // used when an item is deleted
}
