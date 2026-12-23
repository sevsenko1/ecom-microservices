package com.ecommerce.order.service;

import com.ecommerce.order.clients.ProductServiceClient;
import com.ecommerce.order.dto.OrderCreatedEvent;
import com.ecommerce.order.dto.OrderResponse;
import com.ecommerce.order.model.CartItem;
import com.ecommerce.order.model.Order;
import com.ecommerce.order.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OrderService}. The cart, product-service, the database and Kafka are all mocks.
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final String USER_ID = "keycloak-user-1";

    @Mock
    private CartService cartService;
    @Mock
    private ProductServiceClient productServiceClient;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private StreamBridge streamBridge;

    // Runs the code at once; real transactions are tested in OrderConcurrencyTest
    @Spy
    private TransactionOperations transaction = TransactionOperations.withoutTransaction();

    @InjectMocks
    private OrderService orderService;

    @Test
    void createOrder_totalIsPriceTimesQuantity_orderSavedAndEventSent() {
        // Given: 2 x 10.50 and 3 x 2.00 in the cart, and product-service has the stock
        when(cartService.getCartForOrder(USER_ID)).thenReturn(List.of(
                cartItem("1", 2, "10.50"),
                cartItem("2", 3, "2.00")));
        when(productServiceClient.reserveStock(anyList())).thenReturn(ResponseEntity.noContent().build());
        // save() gives back the order it was handed, with an id, like the database would
        when(orderRepository.save(any(Order.class))).thenAnswer(call -> {
            Order order = call.getArgument(0);
            order.setId(99L);
            return order;
        });

        // When
        Optional<OrderResponse> response = orderService.createOrder(USER_ID);

        // Then: 2 x 10.50 + 3 x 2.00 = 27.00
        assertThat(response).isPresent();
        assertThat(response.get().getTotalAmount()).isEqualByComparingTo("27.00");

        ArgumentCaptor<Order> saved = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getItems()).hasSize(2);

        verify(cartService).removeItems(anyList());

        ArgumentCaptor<OrderCreatedEvent> event = ArgumentCaptor.forClass(OrderCreatedEvent.class);
        verify(streamBridge).send(eq("createOrder-out-0"), event.capture());
        assertThat(event.getValue().getOrderId()).isEqualTo(99L);
        assertThat(event.getValue().getTotalAmount()).isEqualByComparingTo("27.00");
    }

    @Test
    void createOrder_notEnoughStock_throws409AndKeepsTheCart() {
        // Given: product-service says 409, someone else took the stock
        when(cartService.getCartForOrder(USER_ID)).thenReturn(List.of(cartItem("1", 2, "10.50")));
        when(productServiceClient.reserveStock(anyList()))
                .thenReturn(ResponseEntity.status(HttpStatus.CONFLICT).build());

        // When + Then: createOrder throws, and the exception carries 409
        assertThatThrownBy(() -> orderService.createOrder(USER_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));

        // ...and nothing happened after the failed reservation
        verify(orderRepository, never()).save(any());
        verify(cartService, never()).removeItems(anyList());
        verify(streamBridge, never()).send(anyString(), any());
    }


    @Test
    void createOrder_emptyCart_returnsEmptyAndAsksForNoStock() {
        // Given: sepet boş
        when(cartService.getCartForOrder(USER_ID)).thenReturn(List.of());

        // When
        Optional<OrderResponse> response = orderService.createOrder(USER_ID);

        // Then: sipariş yok, stok da istenmedi
        assertThat(response).isEmpty();
        verify(productServiceClient, never()).reserveStock(anyList());

    }

    @Test
    void createOrder_saveFails_releasesTheReservedStock() {
        // Given: stock is reserved, then the database blows up while saving
        when(cartService.getCartForOrder(USER_ID)).thenReturn(List.of(cartItem("1", 2, "10.50")));
        when(productServiceClient.reserveStock(anyList())).thenReturn(ResponseEntity.noContent().build());
        when(orderRepository.save(any(Order.class))).thenThrow( new RuntimeException("database down") );

        // When + Then: the error comes out of createOrder
        assertThatThrownBy(() -> orderService.createOrder(USER_ID))
                .isInstanceOf(RuntimeException.class);

        // ...the stock goes back, and the cart is kept
        verify(productServiceClient).releaseStock(anyList()) ;
        verify(cartService, never()).removeItems(anyList());
    }

    // ---- helpers ----

    private static CartItem cartItem(String productId, int quantity, String price) {
        CartItem item = new CartItem();
        item.setUserId(USER_ID);
        item.setProductId(productId);
        item.setQuantity(quantity);
        item.setPrice(new BigDecimal(price));
        return item;
    }
}
