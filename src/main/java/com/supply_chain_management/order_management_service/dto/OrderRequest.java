package com.supply_chain_management.order_management_service.dto;

import lombok.Data;

@Data
public class OrderRequest {
    private Long itemId;
    private String itemName;
    private int quantity;
    private Long supplierId;
}
