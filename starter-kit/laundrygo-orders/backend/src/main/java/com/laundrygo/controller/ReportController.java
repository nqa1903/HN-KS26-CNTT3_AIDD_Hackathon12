package com.laundrygo.controller;

import com.laundrygo.dto.PickupReport;
import com.laundrygo.service.OrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {
    private final OrderService orderService;

    public ReportController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/pickups")
    public PickupReport pickupReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return orderService.pickupReport(from, to);
    }
}