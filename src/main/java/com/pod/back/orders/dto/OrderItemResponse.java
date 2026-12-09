package com.pod.back.orders.dto;

import com.pod.back.entities.OrderItem;
import com.pod.back.entities.ProductVariant;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long id,
        Long productId,
        String productName,
        Long productVariantId,
        String size,
        String color,
        Integer quantity,
        BigDecimal price
) {
    public static OrderItemResponse from(OrderItem item) {
        ProductVariant variant = item.getProductVariant();
        return new OrderItemResponse(
                item.getId(),
                variant.getProduct().getId(),
                variant.getProduct().getName(),
                variant.getId(),
                variant.getSize(),
                variant.getColor(),
                item.getQuantity(),
                item.getPrice()
        );
    }
}
