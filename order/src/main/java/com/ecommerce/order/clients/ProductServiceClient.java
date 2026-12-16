package com.ecommerce.order.clients;

import com.ecommerce.order.dto.ProductResponse;
import com.ecommerce.order.dto.StockItem;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

@HttpExchange
public interface ProductServiceClient {

    @GetExchange("/api/products/{id}")
    ProductResponse getProductDetails(@PathVariable String id);

    /**
     * 204 when every item was reserved, 409 when a product is short (nothing reserved then).
     * The client does not throw on 4xx (see ProductServiceClientConfig), so check the status.
     */
    @PostExchange("/api/products/stock/reserve")
    ResponseEntity<Void> reserveStock(@RequestBody List<StockItem> items);

    @PostExchange("/api/products/stock/release")
    ResponseEntity<Void> releaseStock(@RequestBody List<StockItem> items);
}
