package com.ecommerce.product.service;

import com.ecommerce.product.dto.ProductRequest;
import com.ecommerce.product.dto.ProductResponse;
import com.ecommerce.product.model.Product;
import com.ecommerce.product.repository.ProductRepository;
import com.ecommerce.product.dto.StockItem;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;

    public ProductResponse createProduct(ProductRequest productRequest) {
        Product product= new Product();
        updateProductFromRequest(product,productRequest);
        product.setStockQuantity(productRequest.getStockQuantity());
        Product savedProduct= productRepository.save(product);

        return mapToProductResponse(savedProduct);
    }

    private ProductResponse mapToProductResponse(Product savedProduct) {
        ProductResponse response=new ProductResponse();
        response.setId(savedProduct.getId());
        response.setName(savedProduct.getName());
        response.setActive(savedProduct.getActive());
        response.setCategory(savedProduct.getCategory());
        response.setDescription(savedProduct.getDescription());
        response.setPrice(savedProduct.getPrice());
        response.setImageUrl(savedProduct.getImageUrl());
        response.setStockQuantity(savedProduct.getStockQuantity());
        return response;
    }

    private void updateProductFromRequest(Product product, ProductRequest productRequest) {
        product.setName(productRequest.getName());
        product.setCategory(productRequest.getCategory());
        product.setDescription(productRequest.getDescription());
        product.setPrice(productRequest.getPrice());
        product.setImageUrl(productRequest.getImageUrl());
    }

    /** Changes everything but the stock, see {@link #changeStock}. */
    public Optional<ProductResponse> updateProduct(Long id, ProductRequest productRequest) {
      return   productRepository.findById(id)
                .map(existingProduct ->{
                    updateProductFromRequest(existingProduct,productRequest);
                    Product savedProduct= productRepository.save(existingProduct);
                    return mapToProductResponse(savedProduct);
                });
    }

    @Transactional
    public Optional<ProductResponse> changeStock(Long id, int change) {
        boolean changed = productRepository.changeStock(id, change) == 1;
        Optional<Product> product = productRepository.findByIdAndActiveTrue(id);
        if (!changed && product.isPresent()) {
            throw new InsufficientStockException(id);
        }
        return product.map(this::mapToProductResponse);
    }

    public List<ProductResponse> getAllProducts() {
        return productRepository.findByActiveTrue().stream()
                .map(this::mapToProductResponse)
                .collect(Collectors.toList());
    }

    public boolean deleteProduct(Long id) {
        return productRepository.findById(id)
                .map(product -> {
                    product.setActive(false);
                    productRepository.save(product);
                    return true;
                }).orElse(false);
    }

    public List<ProductResponse> searchProducts(String keyword) {
        return productRepository.searchProducts(keyword).stream()
                .map(this:: mapToProductResponse)
                .collect(Collectors.toList());
    }

    /**
     * Takes stock for every item, or for none: if one product is short, the exception rolls back
     * the decreases already made in this transaction.
     */
    @Transactional
    public void reserveStock(List<StockItem> items) {
        // Same lock order for every request, so two orders with the same products cannot deadlock.
        validated(items).stream()
                .sorted(Comparator.comparing(StockItem::productId))
                .forEach(item -> {
                    if (productRepository.decreaseStock(item.productId(), item.quantity()) == 0) {
                        throw new InsufficientStockException(item.productId());
                    }
                });
    }

    /** Gives back stock taken by {@link #reserveStock}, e.g. when the order could not be saved. */
    @Transactional
    public void releaseStock(List<StockItem> items) {
        validated(items).stream()
                .sorted(Comparator.comparing(StockItem::productId))
                .forEach(item -> productRepository.increaseStock(item.productId(), item.quantity()));
    }

    private List<StockItem> validated(List<StockItem> items) {
        if (items == null || items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No items");
        }
        for (StockItem item : items) {
            // A negative quantity would turn "decrease" into "increase".
            if (item.productId() == null || item.quantity() == null || item.quantity() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Each item needs a productId and a positive quantity");
            }
        }
        return items;
    }

    public Optional<ProductResponse> getProductById(String id) {
        return productRepository.findByIdAndActiveTrue(Long.valueOf(id))
                .map(this::mapToProductResponse);
    }
}
