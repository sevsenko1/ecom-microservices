package com.ecommerce.order.service;

import com.ecommerce.order.dto.OrderCreatedEvent;
import com.ecommerce.order.dto.OrderItemDTO;
import com.ecommerce.order.dto.OrderResponse;

import com.ecommerce.order.model.CartItem;
import com.ecommerce.order.model.Order;
import com.ecommerce.order.model.OrderItem;
import com.ecommerce.order.model.OrderStatus;
import com.ecommerce.order.repository.OrderRepository;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.dto.StockItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;


@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {
    private final CartService cartService;
    private final ProductServiceClient productServiceClient;
    private final OrderRepository orderRepository;
    private final StreamBridge streamBridge;
    private final TransactionOperations transaction;

    public Optional<OrderResponse> createOrder(String userId) {
        List<StockItem> reservedStock = new ArrayList<>();
        Order savedOrder;
        try {
            savedOrder = transaction.execute(status -> placeOrder(userId, reservedStock));
        } catch (RuntimeException e) {
            if (!reservedStock.isEmpty()) {
                // The order does not exist, so the stock taken for it must go back.
                log.error("Saving the order failed for user {}; releasing reserved stock", userId, e);
                releaseStock(reservedStock);
            }
            throw e;
        }
        if (savedOrder == null) {
            return Optional.empty();
        }

        // Only now is the order really in the database, so only now may others hear about it.
        // publish order created event
        OrderCreatedEvent event=new OrderCreatedEvent(
                savedOrder.getId(),
                savedOrder.getUserId(),
                savedOrder.getStatus(),
                savedOrder.getTotalAmount(),
                mapToOrderItemDTOs(savedOrder.getItems()),
                savedOrder.getCreatedAt()
                );
        streamBridge.send("createOrder-out-0",event);
        return Optional.of(mapToOrderResponse(savedOrder));
    }

    public List<OrderResponse> getOrders(String userId) {
        return orderRepository.findByUserIdOrderByIdDesc(userId).stream()
                .map(this::mapToOrderResponse)
                .toList();
    }

    /**
     * Runs in one transaction that starts by locking the cart. A second click waits for that lock
     * and then finds the cart empty, instead of ordering the same items again.
     * @param reservedStock filled once product-service has taken the stock
     * @return the saved order, or null if the cart is empty
     */
    private Order placeOrder(String userId, List<StockItem> reservedStock) {
        List<CartItem> cartItems = cartService.getCartForOrder(userId);
        if (cartItems.isEmpty()) {
            return null;
        }

        // Take the stock first: if a product ran out since it was added to the cart, stop here.
        List<StockItem> stockItems = cartItems.stream()
                .map(item -> new StockItem(item.getProductId(), item.getQuantity()))
                .toList();
        ResponseEntity<Void> reservation = productServiceClient.reserveStock(stockItems);
        if (reservation == null || !reservation.getStatusCode().is2xxSuccessful()) {
            log.warn("Order rejected for user {}: stock reservation returned {}", userId,
                    reservation == null ? "no response" : reservation.getStatusCode());
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough stock for the items in the cart");
        }
        reservedStock.addAll(stockItems);

        Order order = saveOrder(userId, cartItems);
        cartService.removeItems(cartItems);
        return order;
    }

    private void releaseStock(List<StockItem> stockItems) {
        try {
            productServiceClient.releaseStock(stockItems);
        } catch (RuntimeException releaseError) {
            // Nothing more we can do here; the log line is what lets someone fix the stock by hand.
            log.error("Could not release stock {}; product stock is now too low", stockItems, releaseError);
        }
    }

    private Order saveOrder(String userId, List<CartItem> cartItems) {
        //calculate total price

        BigDecimal totalPrice= cartItems.stream()
                .map(item -> item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO,BigDecimal::add); // sum of unit price x quantity
        //create order

        Order order=new Order();
        order.setUserId(userId);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setTotalAmount(totalPrice);
        List<OrderItem> orderItems= cartItems.stream()
                .map(item -> new OrderItem(
                        null,
                        item.getProductId(),
                        item.getQuantity(),
                        item.getPrice(),
                        order
                ))
                .toList();
        order.setItems(orderItems); // we converted cartitems to orderItem  as list
        return orderRepository.save(order);
    }

    private List<OrderItemDTO> mapToOrderItemDTOs(List<OrderItem> items){
        return items.stream()
                .map(item -> new OrderItemDTO(
                        item.getId(),
                        item.getProductId(),
                        item.getQuantity(),
                        item.getPrice(),
                        item.getPrice().multiply(new BigDecimal(item.getQuantity()))
                                )).collect(Collectors.toList());
    }
    private OrderResponse mapToOrderResponse(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getItems().stream()
                        .map(orderItem -> new OrderItemDTO(
                                orderItem.getId(),
                                orderItem.getProductId(),
                                orderItem.getQuantity(),
                                orderItem.getPrice(),
                                orderItem.getPrice().multiply(new BigDecimal(orderItem.getQuantity()))
                        ))
                        .toList(),
                order.getCreatedAt()
                );
    }
}
