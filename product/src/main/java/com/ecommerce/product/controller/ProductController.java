package com.ecommerce.product.controller;

import com.ecommerce.product.dto.ProductRequest;
import com.ecommerce.product.dto.ProductResponse;
import com.ecommerce.product.dto.StockChange;
import com.ecommerce.product.dto.StockItem;
import com.ecommerce.product.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.service.annotation.GetExchange;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/products")
public class ProductController {


    private final ProductService productService;

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(@Validated(ProductRequest.OnCreate.class) @RequestBody ProductRequest productRequest){
        return new ResponseEntity<ProductResponse>(productService.createProduct(productRequest),
                HttpStatus.CREATED);
    }

    @GetMapping
    public ResponseEntity<List<ProductResponse>> getProducts(){
        return  ResponseEntity.ok(productService.getAllProducts());
    }

    @GetMapping("/simulate")
    public ResponseEntity<String> simulateFailure(@RequestParam(defaultValue = "false")boolean fail){
        if(fail){
            throw new RuntimeException("Simulated failure FOR TESTING!");
        }
        return  ResponseEntity.ok("Product Service is OK!");
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProductById
            (@PathVariable String id){
        return  (productService.getProductById(id))
                .map(ResponseEntity::ok)
                .orElseGet(()-> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> updateProduct(
            @PathVariable Long id,
            @Valid @RequestBody ProductRequest productRequest){
        return productService.updateProduct(id,productRequest)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());

    }

    /** Restocks or corrects a product. Relative on purpose: "+5" stays right even if one is sold meanwhile. */
    @PatchMapping("/{id}/stock")
    public ResponseEntity<ProductResponse> changeStock(
            @PathVariable Long id,
            @Valid @RequestBody StockChange stockChange){
        return productService.changeStock(id, stockChange.change())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping ("/{id}")
    public ResponseEntity<Void> deleteProduct(
            @PathVariable Long id){
             boolean deleted= productService.deleteProduct(id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();


    }

    /**
     * Called by order-service (through Eureka, not the gateway) when an order is placed.
     * 204 if every item was reserved; 409 if any product is short, and then nothing is reserved.
     * Through the gateway this needs the PRODUCT role like every other write.
     */
    @PostMapping("/stock/reserve")
    public ResponseEntity<Void> reserveStock(@RequestBody List<StockItem> items) {
        productService.reserveStock(items);
        return ResponseEntity.noContent().build();
    }

    /** Gives reserved stock back, e.g. when order-service could not save the order. */
    @PostMapping("/stock/release")
    public ResponseEntity<Void> releaseStock(@RequestBody List<StockItem> items) {
        productService.releaseStock(items);
        return ResponseEntity.noContent().build();
    }

    @GetMapping ("/search")
    public ResponseEntity<List<ProductResponse>> searchProducts(@RequestParam String keyword){
        return  ResponseEntity.ok(productService.searchProducts(keyword));


    }
}
