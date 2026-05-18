package com.supply_chain_management.order_management_service.service;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import com.supply_chain_management.order_management_service.entity.Order;
import com.supply_chain_management.order_management_service.dto.ItemRequest;
import com.supply_chain_management.order_management_service.dto.ItemResponse;
import com.supply_chain_management.order_management_service.dto.OrderRequest;
import com.supply_chain_management.order_management_service.dto.OrderResponse;
import com.supply_chain_management.order_management_service.enums.OrderStatus;
import com.supply_chain_management.order_management_service.repository.OrderRepository;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository orderRepository;

    @Autowired
    private RestTemplate restTemplate;

    private static final String INVENTORY_SERVICE_URL = "http://localhost:8081/inventory/";

    private double fetchItemCost(Long itemId) {
        String getItemUrl = INVENTORY_SERVICE_URL + "/item/" + itemId;
        ItemResponse itemResponse = restTemplate.getForObject(getItemUrl, ItemResponse.class);
        if (itemResponse == null) {
            throw new RuntimeException("Failed to fetch item details for item: " + itemId);
        }
        return itemResponse.getCost();
    }

    private void updateInventory(Long itemId, int quantity, String itemName) {
        String updateUrl = INVENTORY_SERVICE_URL + "/update/" + itemId;
        double cost = fetchItemCost(itemId);
        String getItemUrl = INVENTORY_SERVICE_URL + "/item/" + itemId;
        try {
            ItemResponse itemResponse = restTemplate.getForObject(getItemUrl, ItemResponse.class);
            if (itemResponse == null) {
                throw new RuntimeException("Failed to fetch item details for item: " + itemId);
            }
            int updatedQuantity = itemResponse.getQuantity() - quantity;
            if (updatedQuantity < 0) {
                throw new RuntimeException("Insufficient stock to update for item: " + itemId);
            }
            ItemRequest updateRequest = new ItemRequest();
            updateRequest.setItemName(itemResponse.getItemName());
            updateRequest.setCost(cost);
            updateRequest.setQuantity(updatedQuantity);
            ResponseEntity<String> updateResponse = restTemplate.exchange(
                    updateUrl, HttpMethod.PUT, new HttpEntity<>(updateRequest), String.class
            );

            if (updateResponse.getStatusCode() != HttpStatus.OK) {
                throw new RuntimeException("Failed to update inventory for item: " + itemId);
            }
        } catch (Exception e) {
            throw new RuntimeException("Error updating inventory for item " + itemId + ": " + e.getMessage(), e);
        }
    }

    public OrderResponse placeOrder(OrderRequest request) {
        String checkAvailabilityUrl = INVENTORY_SERVICE_URL + "/check-availability/" + request.getItemId() + "/" + request.getQuantity();
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(checkAvailabilityUrl, String.class);
            if (response.getStatusCode() == HttpStatus.OK) {
                double cost = fetchItemCost(request.getItemId());
                Order order = new Order();
                order.setItemName(request.getItemName());
                order.setQuantity(request.getQuantity());
                order.setStatus(OrderStatus.PENDING);
                order.setItemId(request.getItemId());
                order.setTotalCost(cost * request.getQuantity());
                order.setSupplierId(request.getSupplierId());
                Order savedOrder = orderRepository.save(order);
                updateInventory(request.getItemId(), request.getQuantity(), request.getItemName());
                return mapToResponse(savedOrder);
            } else {
                throw new RuntimeException("Insufficient inventory for item: " + request.getItemId());
            }
        } catch (Exception e) {
            throw new RuntimeException("Error checking inventory: " + e.getMessage());
        }
    }

    public OrderResponse updateOrderStatus(Long orderId, OrderStatus status) {
        try {
            Optional<Order> optionalOrder = orderRepository.findById(orderId);
            if (optionalOrder.isPresent()) {
                Order order = optionalOrder.get();
                if (order.getStatus() == OrderStatus.CANCELLED) {
                    throw new RuntimeException("Order is already cancelled and cannot be changed to another status");
                }
                if (status == OrderStatus.CANCELLED) {
                    try {
                        updateInventory(order.getItemId(), -order.getQuantity(), order.getItemName());
                    } catch (Exception e) {
                        throw new RuntimeException("Failed to update inventory when cancelling order: " + e.getMessage(), e);
                    }
                }
                order.setStatus(status);
                try {
                    Order updatedOrder = orderRepository.save(order);
                    return mapToResponse(updatedOrder);
                } catch (Exception e) {
                    throw new RuntimeException("Error saving order with updated status: " + e.getMessage(), e);
                }
            } else {
                throw new RuntimeException("Order not found");
            }
        } catch (Exception ex) {
            throw ex;
        }
    }

    public OrderResponse updateOrderDetails(Long orderId, OrderRequest orderRequest) {
        Optional<Order> optionalOrder = orderRepository.findById(orderId);
        if (optionalOrder.isPresent()) {
            Order order = optionalOrder.get();
            if (order.getStatus() != OrderStatus.PENDING) {
                throw new RuntimeException("Order is not in PENDING status and cannot be updated");
            }
            boolean itemChanged = !order.getItemId().equals(orderRequest.getItemId());
            int quantityDifference = orderRequest.getQuantity() - order.getQuantity();
            double cost = fetchItemCost(orderRequest.getItemId());
            if (itemChanged) {
                updateInventory(order.getItemId(), -order.getQuantity(), order.getItemName());
                String checkAvailabilityUrl = INVENTORY_SERVICE_URL + "/check-availability/" + orderRequest.getItemId() + "/" + orderRequest.getQuantity();
                ResponseEntity<String> response = restTemplate.getForEntity(checkAvailabilityUrl, String.class);
                if (response.getStatusCode() != HttpStatus.OK) {
                    throw new RuntimeException("Insufficient inventory for the new item: " + orderRequest.getItemId());
                }
                order.setItemId(orderRequest.getItemId());
                order.setItemName(orderRequest.getItemName());
                updateInventory(orderRequest.getItemId(), orderRequest.getQuantity(), orderRequest.getItemName());
            } else {
                if (quantityDifference > 0) {
                    String checkAvailabilityUrl = INVENTORY_SERVICE_URL + "/check-availability/" + orderRequest.getItemId() + "/" + quantityDifference;
                    ResponseEntity<String> response = restTemplate.getForEntity(checkAvailabilityUrl, String.class);
                    if (response.getStatusCode() != HttpStatus.OK) {
                        throw new RuntimeException("Insufficient inventory for item: " + orderRequest.getItemId());
                    }
                    updateInventory(orderRequest.getItemId(), quantityDifference, orderRequest.getItemName());
                } else if (quantityDifference < 0) {
                    updateInventory(orderRequest.getItemId(), quantityDifference, orderRequest.getItemName());
                }
            }
            order.setQuantity(orderRequest.getQuantity());
            order.setTotalCost(cost * orderRequest.getQuantity());
            Order updatedOrder = orderRepository.save(order);
            return mapToResponse(updatedOrder);
        } else {
            throw new RuntimeException("Order not found");
        }
    }

    public List<OrderResponse> getAllOrders() {
        List<Order> orders = orderRepository.findAll();
        return orders.stream().map(this::mapToResponse).toList();
    }

    private OrderResponse mapToResponse(Order order) {
        OrderResponse response = new OrderResponse();
        response.setOrderId(order.getId());
        response.setItemId(order.getItemId());
        response.setItemName(order.getItemName());
        response.setQuantity(order.getQuantity());
        response.setStatus(order.getStatus());
        response.setTotalCost(order.getTotalCost());
        response.setSupplierId(order.getSupplierId());
        return response;
    }
}