package com.ecommerce.order.repository;

import com.ecommerce.order.model.CartItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface CartItemRepository extends JpaRepository<CartItem,Long> {
    CartItem findByUserIdAndProductId(String userId, String productId);

    List<CartItem> findByUserId(String userId);

    /** Reads the cart and locks its lines until the transaction ends; a second caller waits here. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CartItem c WHERE c.userId = :userId ORDER BY c.id")
    List<CartItem> findByUserIdForUpdate(@Param("userId") String userId);

    /**
     * Adds a line, or raises the quantity if the product is already in the cart. One statement, so
     * requests that arrive together cannot both insert a line or overwrite each other's quantity.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO cart_item (user_id, product_id, quantity, price, created_at, updated_at)
            VALUES (:userId, :productId, :quantity, :price, LOCALTIMESTAMP, LOCALTIMESTAMP)
            ON CONFLICT (user_id, product_id) DO UPDATE
            SET quantity = cart_item.quantity + EXCLUDED.quantity,
                price = EXCLUDED.price,
                updated_at = EXCLUDED.updated_at
            """)
    void addQuantity(@Param("userId") String userId, @Param("productId") String productId,
                     @Param("quantity") int quantity, @Param("price") BigDecimal price);
}
