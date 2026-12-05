package org.example.website.service;

import lombok.RequiredArgsConstructor;
import org.example.website.entity.DailyBusinessReport;
import org.example.website.entity.Order;
import org.example.website.entity.OrderItem;
import org.example.website.repository.DailyBusinessReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class DailyBusinessReportService {

    private final DailyBusinessReportRepository dailyBusinessReportRepository;

    /**
     * 增加當日新註冊用戶數
     * 注意：這裡不加 @Transactional，讓它跟隨調用者（UserService.register）的事務
     */
    public void incrementNewUsers() {
        LocalDate today = LocalDate.now();

        // 1. 嘗試原子更新今天的記錄
        int updatedRows = dailyBusinessReportRepository.incrementNewUsers(today);

        // 2. 如果更新行數為 0，說明今天還沒有生成報表記錄，需要新建一條
        if (updatedRows == 0) {
            DailyBusinessReport report = new DailyBusinessReport();
            report.setReportDate(today);
            report.setNewUsers(1); // 第一個註冊的用戶
            dailyBusinessReportRepository.save(report);
        }
    }

    @Transactional
    public void updateDailyReport(Order order) {
        LocalDate today = LocalDate.now();
        DailyBusinessReport report = dailyBusinessReportRepository.findByReportDate(today)
                .orElseGet(() -> {
                    DailyBusinessReport newReport = new DailyBusinessReport();
                    newReport.setReportDate(today);
                    return newReport;
                });

        BigDecimal orderAmount = order.getTotalAmount();
        Integer totalItemsSold = calculateTotalItemsSold(order);

        // 1. 更新【全平台总计】数据 (无论线上线下都要加)
        report.setTotalOrders(report.getTotalOrders() + 1);
        report.setTotalItemsSold(report.getTotalItemsSold() + totalItemsSold);

        // 累加全平台总 GMV
        report.setTotalGmv(report.getTotalGmv().add(orderAmount));

        // 2. 区分线上/线下业绩
        if ("ONLINE".equals(order.getOrderSource())) {
            report.setOnlineGmv(report.getOnlineGmv().add(orderAmount));
            report.setOnlineOrders(report.getOnlineOrders() + 1);

            // 累加线上售出件数
            report.setOnlineItemsSold(report.getOnlineItemsSold() + totalItemsSold);
        }
        // 注意：如果是线下订单调用此方法（虽然目前逻辑是线下走另一个方法），
        // 这里也可以加 else 分支处理 offlineItemsSold，但为了保持你原有的架构，
        // 线下逻辑主要在 OrderService 的 updateStoreDailyReportForPickup 中处理。

        dailyBusinessReportRepository.save(report);
    }

    /**
     * 計算訂單中的商品總數量
     */
    private Integer calculateTotalItemsSold(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            return 0;
        }

        return order.getItems().stream()
                .map(OrderItem::getQuantity)
                .reduce(0, Integer::sum);
    }

    /**
     * 增加當日新增出售申請數
     * 注意：這裡加上 @Transactional 確保 @Modifying 更新能正常執行
     */
    @Transactional
    public void incrementNewSellApplications() {
        LocalDate today = LocalDate.now();
        // 1. 嘗試原子更新今天的記錄
        int updatedRows = dailyBusinessReportRepository.incrementNewSellApplications(today);

        // 2. 如果更新行數為 0，說明今天還沒有生成報表記錄，需要新建一條
        if (updatedRows == 0) {
            DailyBusinessReport report = new DailyBusinessReport();
            report.setReportDate(today);
            report.setNewSellApplications(1);
            dailyBusinessReportRepository.save(report);
        }
    }
}