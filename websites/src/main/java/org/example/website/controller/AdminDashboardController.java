package org.example.website.controller;

import org.example.website.entity.*;
import org.example.website.repository.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin")
public class AdminDashboardController {

    private final SellApplicationRepository sellApplicationRepository;
    private final DailyBusinessReportRepository dailyReportRepo;
    private final StoreDailyReportRepository storeReportRepo;
    private final OrderRepository orderRepo;
    private final OfflineStoreRepository offlineStoreRepository;
    private final UserRepository userRepository; // 構造器注入

    public AdminDashboardController(SellApplicationRepository sellApplicationRepository, DailyBusinessReportRepository dailyReportRepo, StoreDailyReportRepository storeReportRepo, OrderRepository orderRepo, OfflineStoreRepository offlineStoreRepository, UserRepository userRepository) {
        this.sellApplicationRepository = sellApplicationRepository;
        this.dailyReportRepo = dailyReportRepo;
        this.storeReportRepo = storeReportRepo;
        this.orderRepo = orderRepo;
        this.offlineStoreRepository = offlineStoreRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        // ================= 0. 基礎時間與日期準備 =================
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.plusDays(1).atStartOfDay();

        // ================= 1. 今日總營收與成本統計 =================
        // A. 線上數據
        DailyBusinessReport onlineReport = dailyReportRepo.findByReportDate(today).orElse(null);
        BigDecimal onlineGmv = (onlineReport != null && onlineReport.getOnlineGmv() != null) ? onlineReport.getOnlineGmv() : BigDecimal.ZERO;
        BigDecimal onlineRefund = (onlineReport != null && onlineReport.getOnlineRefundAmount() != null) ? onlineReport.getOnlineRefundAmount() : BigDecimal.ZERO;
        BigDecimal onlineAcqCost = (onlineReport != null && onlineReport.getOnlineAcquisitionCost() != null) ? onlineReport.getOnlineAcquisitionCost() : BigDecimal.ZERO;

        // B. 線下門店聚合數據
        BigDecimal offlineGmv = storeReportRepo.sumStoreGmvByDate(today);
        BigDecimal offlineRefund = storeReportRepo.sumStoreRefundAmountByDate(today);
        BigDecimal offlineAcqCost = storeReportRepo.sumStoreAcquisitionCostByDate(today);

        // C. 匯總計算
        BigDecimal todayTotalGmv = onlineGmv.add(offlineGmv);
        BigDecimal totalRefund = onlineRefund.add(offlineRefund);
        BigDecimal totalAcqCost = onlineAcqCost.add(offlineAcqCost);
        BigDecimal todayGrossProfit = todayTotalGmv.subtract(totalRefund).subtract(totalAcqCost);
        boolean isGrossProfitNegative = todayGrossProfit != null && todayGrossProfit.compareTo(BigDecimal.ZERO) < 0;

        // ================= 2. 昨日總營收 & 漲跌幅計算 =================
        DailyBusinessReport yesterdayOnlineReport = dailyReportRepo.findByReportDate(yesterday).orElse(null);
        BigDecimal yOnlineGmv = (yesterdayOnlineReport != null && yesterdayOnlineReport.getOnlineGmv() != null) ? yesterdayOnlineReport.getOnlineGmv() : BigDecimal.ZERO;
        BigDecimal yOfflineGmv = storeReportRepo.sumStoreGmvByDate(yesterday);
        BigDecimal yesterdayTotalGmv = yOnlineGmv.add(yOfflineGmv);

        String gmvTrendPercent = "0.00";
        if (yesterdayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal diff = todayTotalGmv.subtract(yesterdayTotalGmv);
            BigDecimal ratio = diff.divide(yesterdayTotalGmv, 4, RoundingMode.HALF_UP);
            gmvTrendPercent = ratio.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP).toPlainString();
        } else if (todayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            gmvTrendPercent = "100.00";
        }

        // ================= 3. 獲取各門店今日營收明細 =================
        List<StoreDailyReport> storeReports = storeReportRepo.findByReportDateWithStore(today);

        // ================= 4. 今日訂單量統計 =================
        long onlineOrders = orderRepo.countTodayOnlineOrders(startOfDay, endOfDay);
        long offlineOrders = orderRepo.countTodayOfflineOrders(startOfDay, endOfDay);
        long totalOrders = onlineOrders + offlineOrders;

        // ================= 5. 今日出售申請統計 (按門店分組) =================
        List<OfflineStore> allStores = offlineStoreRepository.findAll();
        List<Map<String, Object>> newAppsByStore = new ArrayList<>();
        long totalNewApps = 0;

        for (OfflineStore store : allStores) {
            long count = sellApplicationRepository.countByCreatedAtTodayAndStoreId(
                    startOfDay, endOfDay, String.valueOf(store.getStoreId()));

            if (count <= 0) continue; // 今日掛零的門店直接跳過，不傳給前端

            Map<String, Object> map = new HashMap<>();
            map.put("storeId", store.getStoreId());
            map.put("storeName", store.getName());
            map.put("isActive", store.getIsActive());
            map.put("count", count);

            newAppsByStore.add(map);
            totalNewApps += count;
        }
        // 按數量降序排列，讓有申請的門店排在最前面
        newAppsByStore.sort((a, b) -> Long.compare((long)b.get("count"), (long)a.get("count")));

        // ================= 6. 待鑑定申請數 =================
        long pendingAppraisals = sellApplicationRepository.countByStatus(SellApplication.ApplicationStatus.PENDING);

        // ================= 6.1 待鑑定申請明細 (按門店分組) =================
        List<Map<String, Object>> pendingAppsByStore = new ArrayList<>();
        for (OfflineStore store : allStores) {
            long count = sellApplicationRepository.countByStatusAndStoreId(
                    SellApplication.ApplicationStatus.PENDING,
                    String.valueOf(store.getStoreId())
            );

            if (count <= 0) continue; // 待鑑定數量為 0 的門店跳過

            Map<String, Object> map = new HashMap<>();
            map.put("storeId", store.getStoreId());
            map.put("storeName", store.getName());
            map.put("isActive", store.getIsActive());
            map.put("count", count);

            pendingAppsByStore.add(map);
        }
        pendingAppsByStore.sort((a, b) -> Long.compare((long)b.get("count"), (long)a.get("count")));

        // ================= 7. 今日訂單渠道明細 (件數 = Σ order_item.quantity) =================
        List<Object[]> rawStats = orderRepo.countTodayOrderItemsGroupedByChannel(startOfDay, endOfDay);
        List<Map<String, Object>> orderDetailsByChannel = new ArrayList<>();
        long totalItemsSold = 0L;
        long totalPaidOrders = 0L;

        if (rawStats != null) {
            for (Object[] row : rawStats) {
                String source = (String) row[0];
                String storeName = (String) row[1];
                long itemCount = row[2] != null ? ((Number) row[2]).longValue() : 0L;
                long orderCount = row[3] != null ? ((Number) row[3]).longValue() : 0L;

                Map<String, Object> map = new HashMap<>();
                map.put("channelName", "ONLINE".equals(source) ? "线上商城" : (storeName != null ? storeName : "未知门店"));
                map.put("itemCount", itemCount);
                map.put("orderCount", orderCount);
                orderDetailsByChannel.add(map);

                totalItemsSold += itemCount;
                totalPaidOrders += orderCount;
            }
        }
        // 排序：线上商城第一，其餘按件數降序
        orderDetailsByChannel.sort((a, b) -> {
            if ("线上商城".equals(a.get("channelName"))) return -1;
            if ("线上商城".equals(b.get("channelName"))) return 1;
            return Long.compare((long) b.get("itemCount"), (long) a.get("itemCount"));
        });

        // ================= 7.5 今日收購成本渠道明細 =================
        List<Map<String, Object>> acquisitionCostDetailsByChannel = new ArrayList<>();
        BigDecimal totalAcqCostForModal = BigDecimal.ZERO;

        // A. 線上收購成本
        if (onlineAcqCost.compareTo(BigDecimal.ZERO) > 0) {
            Map<String, Object> onlineMap = new HashMap<>();
            onlineMap.put("channelName", "線上總倉");
            onlineMap.put("acquisitionCost", onlineAcqCost);
            onlineMap.put("orderCount", 0); // 收購訂單數（預留字段）
            acquisitionCostDetailsByChannel.add(onlineMap);
            totalAcqCostForModal = totalAcqCostForModal.add(onlineAcqCost);
        }

        // B. 線下門店收購成本
        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                BigDecimal storeAcqCost = report.getStoreAcquisitionCost() != null
                        ? report.getStoreAcquisitionCost()
                        : BigDecimal.ZERO;

                // 僅加入有收購成本的門店
                if (storeAcqCost.compareTo(BigDecimal.ZERO) > 0) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("channelName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                    map.put("acquisitionCost", storeAcqCost);
                    map.put("orderCount", 0);
                    acquisitionCostDetailsByChannel.add(map);
                    totalAcqCostForModal = totalAcqCostForModal.add(storeAcqCost);
                }
            }
        }

        // 排序邏輯：線上總倉置頂，其餘按收購成本降序
        acquisitionCostDetailsByChannel.sort((a, b) -> {
            if ("線上總倉".equals(a.get("channelName"))) return -1;
            if ("線上總倉".equals(b.get("channelName"))) return 1;
            return ((BigDecimal) b.get("acquisitionCost")).compareTo((BigDecimal) a.get("acquisitionCost"));
        });

        // ================= 8. 退款比率與門店退款明細 =================
        String refundRatio = "0.00";
        if (todayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal ratio = totalRefund.divide(todayTotalGmv, 4, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            refundRatio = ratio.setScale(2, RoundingMode.HALF_UP).toPlainString();
        }

        List<Map<String, Object>> refundDetailsByStore = new ArrayList<>();
        BigDecimal totalRefundAmountForModal = BigDecimal.ZERO;
        int totalRefundCountForModal = 0;

        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                BigDecimal refundAmt = report.getStoreRefundAmount() != null ? report.getStoreRefundAmount() : BigDecimal.ZERO;
                Integer refundCnt = report.getStoreRefundCount() != null ? report.getStoreRefundCount() : 0;

                if (refundAmt.compareTo(BigDecimal.ZERO) > 0 || refundCnt > 0) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("storeName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                    map.put("isActive", report.getStore() != null ? report.getStore().getIsActive() : true);
                    map.put("refundAmount", refundAmt);
                    map.put("refundCount", refundCnt);
                    refundDetailsByStore.add(map);

                    totalRefundAmountForModal = totalRefundAmountForModal.add(refundAmt);
                    totalRefundCountForModal += refundCnt;
                }
            }
        }
        refundDetailsByStore.sort((a, b) ->
                ((BigDecimal) b.get("refundAmount")).compareTo((BigDecimal) a.get("refundAmount"))
        );

        // ================= 9. 今日新增用戶數 (僅限 CUSTOMER) 與昨日漲跌幅 =================
// 昨日區間：[昨天 00:00, 今天 00:00) —— 正好可以複用 startOfDay 作為結束點
        LocalDateTime yesterdayStart = yesterday.atStartOfDay();
        LocalDateTime yesterdayEnd   = startOfDay;

        long todayNewUsers    = userRepository.countNewUsersByRoleAndPeriod(
                User.Role.CUSTOMER, startOfDay, endOfDay);
        long yesterdayNewUsers = userRepository.countNewUsersByRoleAndPeriod(
                User.Role.CUSTOMER, yesterdayStart, yesterdayEnd);

// 漲跌幅計算（邏輯與 GMV 漲跌幅完全一致，帶正負號）
        String registrationConversionRate = "0.00";
        if (yesterdayNewUsers > 0) {
            BigDecimal diff  = BigDecimal.valueOf(todayNewUsers - yesterdayNewUsers);
            BigDecimal ratio = diff.divide(BigDecimal.valueOf(yesterdayNewUsers), 4, RoundingMode.HALF_UP);
            registrationConversionRate = ratio.multiply(new BigDecimal("100"))
                    .setScale(2, RoundingMode.HALF_UP).toPlainString();
            // 例子：昨天 5 人、今天 3 人 → "-40.00"（下降）
            // 例子：昨天 5 人、今天 8 人 → "60.00"（上升）
        } else if (todayNewUsers > 0) {
            // 昨天 0 人、今天有人 → 視為 +100%
            registrationConversionRate = "100.00";
        }
// 兩者皆 0 → 保持 "0.00"

        model.addAttribute("todayNewUsers", todayNewUsers);
        model.addAttribute("registrationConversionRate", registrationConversionRate);

        // ================= 10. 統一傳遞數據到前端 (Model) =================

        // 10.1 營收與利潤核心指標
        model.addAttribute("todayTotalGmv", todayTotalGmv);
        model.addAttribute("todayGrossProfit", todayGrossProfit);
        model.addAttribute("isGrossProfitNegative", isGrossProfitNegative);
        model.addAttribute("gmvTrendPercent", gmvTrendPercent);
        model.addAttribute("onlineGmvToday", onlineGmv);
        model.addAttribute("offlineGmvToday", offlineGmv);
        model.addAttribute("storeReports", storeReports);
        model.addAttribute("todayRefundAmount", totalRefund);
        model.addAttribute("refundRatio", refundRatio);
        model.addAttribute("refundRatioValue", Double.parseDouble(refundRatio));
        model.addAttribute("refundDetailsByStore", refundDetailsByStore);
        model.addAttribute("totalRefundAmountForModal", totalRefundAmountForModal);
        model.addAttribute("totalRefundCountForModal", totalRefundCountForModal);

        // 10.2 財務明細 Modal 數據
        model.addAttribute("onlineRefund", onlineRefund);
        model.addAttribute("onlineAcqCost", onlineAcqCost);
        model.addAttribute("offlineRefund", offlineRefund);
        model.addAttribute("offlineAcqCost", offlineAcqCost);
        model.addAttribute("showProfitDetailBtn", todayTotalGmv.compareTo(todayGrossProfit) != 0);
        model.addAttribute("todayAcquisitionCost", totalAcqCost);

        // 10.3 訂單量與渠道 Modal 數據
        model.addAttribute("todayOrderCount", totalOrders);
        model.addAttribute("todayOnlineOrders", onlineOrders);
        model.addAttribute("todayStoreOrders", offlineOrders);
        model.addAttribute("orderDetailsByChannel", orderDetailsByChannel);
        model.addAttribute("totalItemsSold", totalItemsSold);
        model.addAttribute("totalPaidOrders", totalPaidOrders);

        // 10.4 出售申請與鑑定數據
        model.addAttribute("todayNewApplications", totalNewApps);
        model.addAttribute("newAppsByStore", newAppsByStore);
        model.addAttribute("pendingAppraisals", pendingAppraisals);
        model.addAttribute("pendingAppsByStore", pendingAppsByStore);

        // 10.5 收購成本明細 Modal 數據 (新增)
        model.addAttribute("acquisitionCostDetailsByChannel", acquisitionCostDetailsByChannel);
        model.addAttribute("totalAcqCostForModal", totalAcqCostForModal);

        return "admin/admin-dashboard";
    }
}
