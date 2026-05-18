package com.supply_chain_management.order_management_service.entity;

import lombok.Data;
import jakarta.persistence.*;
import com.supply_chain_management.order_management_service.enums.OrderStatus;

@Data
@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long itemId;

    private String itemName;

    private int quantity;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private double totalCost;

    private Long supplierId;
}