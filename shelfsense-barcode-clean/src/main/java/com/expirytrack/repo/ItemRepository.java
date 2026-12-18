package com.expirytrack.repo;

import com.expirytrack.model.Item;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ItemRepository extends JpaRepository<Item, Long> {
    // Spring writes the SQL for these from the method names
    List<Item> findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(
            Long userId, String status, String name);
    Optional<Item> findByIdAndUserId(Long id, Long userId);
    List<Item> findByUserId(Long userId);
    // Batches of the same product with the same expiry date
    List<Item> findByUserIdAndStatusAndNameIgnoreCaseAndExpiryDate(
            Long userId, String status, String name, LocalDate expiryDate);
    // Remembers the last item this shop saved with a given barcode
    Optional<Item> findFirstByUserIdAndBarcodeOrderByIdDesc(Long userId, String barcode);
    // Fallback: checks if any shop already saved a product name/category for this barcode
    Optional<Item> findFirstByBarcodeOrderByIdDesc(String barcode);
}
