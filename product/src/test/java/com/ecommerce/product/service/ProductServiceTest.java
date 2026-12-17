package com.ecommerce.product.service;

import com.ecommerce.product.dto.ProductResponse;
import com.ecommerce.product.dto.StockItem;
import com.ecommerce.product.model.Product;
import com.ecommerce.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProductService}. The repository is a mock, so no database is needed.
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void reserveStock_repositoryTakesNothing_throwsInsufficientStock() {
        // Given: the database updated 0 rows, i.e. product 7 has fewer than 3 left
        when(productRepository.decreaseStock(7L, 3)).thenReturn(0);

        // When + Then
        assertThatThrownBy(() -> productService.reserveStock(List.of(new StockItem(7L, 3))))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    void reserveStock_processesProductsInIdOrder() {
        // Given: the order lists product 9 before product 2; both have stock
        when(productRepository.decreaseStock(2L, 1)).thenReturn(1);
        when(productRepository.decreaseStock(9L, 1)).thenReturn(1);

        // When
        productService.reserveStock(List.of(new StockItem(9L, 1), new StockItem(2L, 1)));

        // Then: product 2 is taken first. Every request locks rows in the same order,
        // so two orders for the same products cannot wait on each other (deadlock).
        InOrder order = inOrder(productRepository);
        order.verify(productRepository).decreaseStock(2L, 1);
        order.verify(productRepository).decreaseStock(9L, 1);
    }

    @Test
    void reserveStock_emptyList_throws400() {
        // When + Then: an empty list is refused
        assertThatThrownBy(() -> productService.reserveStock( List.of() ))
                .isInstanceOf( ResponseStatusException.class );
    }

    @Test
    void reserveStock_negativeQuantity_throws400AndNeverTouchesTheDatabase() {
        // When + Then: -5 would turn "decrease" into "increase", so it is refused
        assertThatThrownBy(() -> productService.reserveStock(List.of(new StockItem(7L, -5 ))))
                .isInstanceOf(ResponseStatusException.class);

        // ...and the database was never asked to change the stock
        verify(productRepository, never() ).decreaseStock(anyLong(), anyInt());
    }

    @Test
    void deleteProduct_existingProduct_onlyMarksItInactive() {
        // Given: product 7 exists and is active
        Product product = new Product();
        product.setActive(true);
        when(productRepository.findById(7L)).thenReturn( Optional.of(product) );

        // When
        boolean deleted = productService.deleteProduct(7L);

        // Then: it is not removed from the database, just switched off
        assertThat(deleted).isTrue();
        assertThat(product.getActive()).isFalse();
        verify(productRepository).save(product);
    }

    @Test
    void getProductById_unknownProduct_returnsEmpty() {
        // Given: no active product with id 99
        when(productRepository.findByIdAndActiveTrue(99L)).thenReturn( Optional.empty() );

        // When
        Optional<ProductResponse> result = productService.getProductById("99");

        // Then
        assertThat(result).isEmpty() ;
    }
}
