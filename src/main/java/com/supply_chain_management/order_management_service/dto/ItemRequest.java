package com.supply_chain_management.order_management_service.dto;

import lombok.Data;

@Data
public class ItemRequest {
    private String itemName;
    private int quantity;
    private double cost;
}
