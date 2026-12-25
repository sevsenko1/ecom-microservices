package com.ecommerce.mcpserver;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The tools an AI assistant can use. It chooses one by reading the descriptions, so they are
 * written for the assistant. Both only read; nothing here can change the shop.
 */
@Component
public class ShopTools {

    private final ShopClient shopClient;

    public ShopTools(ShopClient shopClient) {
        this.shopClient = shopClient;
    }

    @McpTool(name = "search_products",
            description = "Finds products in the shop that are in stock, by a word in their name. "
                    + "Returns every match with price, stock and category, so filter or compare the results yourself.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false))
    public List<Product> searchProducts(
            @McpToolParam(description = "Part of the product name, e.g. 'keyboard'. Leave it out to get all products.",
                    required = false) String keyword) {
        return shopClient.search(keyword == null ? "" : keyword);
    }

    @McpTool(name = "get_product",
            description = "Gets one product by its id. Use search_products first if you do not know the id.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false))
    public Product getProduct(@McpToolParam(description = "The product id, e.g. 42") long id) {
        return shopClient.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("There is no product with id " + id));
    }
}
