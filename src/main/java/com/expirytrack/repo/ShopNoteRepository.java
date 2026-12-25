package com.expirytrack.repo;

import com.expirytrack.model.ShopNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ShopNoteRepository extends JpaRepository<ShopNote, Long> {
    List<ShopNote> findByUserIdOrderByDoneAscNoteDateAscIdDesc(Long userId);
    List<ShopNote> findByUserIdAndNoteDateOrderByDoneAscIdDesc(Long userId, LocalDate noteDate);
    Optional<ShopNote> findByIdAndUserId(Long id, Long userId);
    void deleteByUserIdAndDoneTrue(Long userId);
}
