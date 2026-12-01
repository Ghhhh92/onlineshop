package com.onlineshop.dto;

import java.time.LocalDateTime;
import java.util.List;

public record LogisticsInfo(String logisticsCompany, String trackingNo, List<Node> nodes) {
    public record Node(Long id, String status, String description, LocalDateTime time) {
    }
}
