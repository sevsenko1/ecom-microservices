package com.ecommerce.order.repository;

import com.ecommerce.order.model.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderRepository extends JpaRepository<Order,Long> {

    /** One user's orders, newest first. The items come with the same query, not with one more per order. */
    @EntityGraph(attributePaths = "items")
    List<Order> findByUserIdOrderByIdDesc(String userId);
}
