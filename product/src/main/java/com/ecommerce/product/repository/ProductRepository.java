package com.ecommerce.product.repository;

import com.ecommerce.product.model.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product,Long> {
    List<Product> findByActiveTrue();

    @Query("SELECT p FROM products p WHERE p.active=true AND p.stockQuantity > 0 AND LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword,'%'))")
    List<Product> searchProducts(@Param("keyword") String keyword);

    Optional<Product> findByIdAndActiveTrue(Long id);

    /**
     * Takes {@code quantity} units in one statement, only if enough are left. The check and the
     * update happen together in the database, so two concurrent orders cannot both take the last unit.
     * @return 1 if the stock was decreased, 0 if the product is missing, inactive or short of stock
     */
    @Modifying
    @Query("UPDATE products p SET p.stockQuantity = p.stockQuantity - :quantity " +
            "WHERE p.id = :id AND p.active = true AND p.stockQuantity >= :quantity")
    int decreaseStock(@Param("id") Long id, @Param("quantity") int quantity);

    @Modifying
    @Query("UPDATE products p SET p.stockQuantity = p.stockQuantity + :quantity WHERE p.id = :id")
    int increaseStock(@Param("id") Long id, @Param("quantity") int quantity);

    /** @return 0 if the product is missing or inactive, or if the stock would drop below zero */
    @Modifying
    @Query("UPDATE products p SET p.stockQuantity = p.stockQuantity + :change " +
            "WHERE p.id = :id AND p.active = true AND p.stockQuantity + :change >= 0")
    int changeStock(@Param("id") Long id, @Param("change") int change);
}
