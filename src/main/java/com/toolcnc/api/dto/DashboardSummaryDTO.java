package com.toolcnc.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardSummaryDTO {
    private BigDecimal totalSales;
    private Long totalOrders;
    private Long totalProducts;
    private Long activeUsers;
    private List<RecentOrderDTO> recentOrders;
    private List<LowStockProductDTO> lowStockProducts;
}
