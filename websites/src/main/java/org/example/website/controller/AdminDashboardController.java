package org.example.website.controller;

import org.example.website.dto.Result;
import org.example.website.dto.SalesAnalysisRequest;
import org.example.website.entity.*;
import org.example.website.repository.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin")
public class AdminDashboardController {

    private final SellApplicationRepository sellApplicationRepository;
    private final DailyBusinessReportRepository dailyReportRepo;
    private final StoreDailyReportRepository storeReportRepo;
    private final OrderRepository orderRepo;
    private final OfflineStoreRepository offlineStoreRepository;
    private final StoreDailyReportRepository storeDailyReportRepository;
    private final QuarterlySalesReportRepository quarterlySalesReportRepository;

    public AdminDashboardController(SellApplicationRepository sellApplicationRepository,
                                    DailyBusinessReportRepository dailyReportRepo,
                                    StoreDailyReportRepository storeReportRepo,
                                    OrderRepository orderRepo,
                                    OfflineStoreRepository offlineStoreRepository, StoreDailyReportRepository storeDailyReportRepository, QuarterlySalesReportRepository quarterlySalesReportRepository) {
        this.sellApplicationRepository = sellApplicationRepository;
        this.dailyReportRepo = dailyReportRepo;
        this.storeReportRepo = storeReportRepo;
        this.orderRepo = orderRepo;
        this.offlineStoreRepository = offlineStoreRepository;
        this.storeDailyReportRepository = storeDailyReportRepository;
        this.quarterlySalesReportRepository = quarterlySalesReportRepository;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        // ================= 0. 基礎時間與日期準備 =================
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.plusDays(1).atStartOfDay();

        // ================= 1. 今日總營收與成本統計 (直接從 DailyBusinessReport 讀取匯總數據) =================
        DailyBusinessReport todayReport = dailyReportRepo.findByReportDate(today).orElse(null);

        // 1.1 GMV (營業額)
        BigDecimal todayTotalGmv = (todayReport != null && todayReport.getTotalGmv() != null) ? todayReport.getTotalGmv() : BigDecimal.ZERO;
        BigDecimal onlineGmv = (todayReport != null && todayReport.getOnlineGmv() != null) ? todayReport.getOnlineGmv() : BigDecimal.ZERO;
        BigDecimal offlineGmv = (todayReport != null && todayReport.getOfflineGmv() != null) ? todayReport.getOfflineGmv() : BigDecimal.ZERO;

        // 1.2 退款與收購成本 (同樣直接讀取匯總字段)
        BigDecimal totalRefund = (todayReport != null && todayReport.getTotalRefundAmount() != null) ? todayReport.getTotalRefundAmount() : BigDecimal.ZERO;
        BigDecimal totalAcqCost = (todayReport != null && todayReport.getTotalAcquisitionCost() != null) ? todayReport.getTotalAcquisitionCost() : BigDecimal.ZERO;

        // 為了兼容 Modal 的單獨顯示，保留線上/線下拆分變量
        BigDecimal onlineRefund = (todayReport != null && todayReport.getOnlineRefundAmount() != null) ? todayReport.getOnlineRefundAmount() : BigDecimal.ZERO;
        BigDecimal offlineRefund = (todayReport != null && todayReport.getOfflineRefundAmount() != null) ? todayReport.getOfflineRefundAmount() : BigDecimal.ZERO;
        BigDecimal onlineAcqCost = (todayReport != null && todayReport.getOnlineAcquisitionCost() != null) ? todayReport.getOnlineAcquisitionCost() : BigDecimal.ZERO;
        BigDecimal offlineAcqCost = (todayReport != null && todayReport.getOfflineAcquisitionCost() != null) ? todayReport.getOfflineAcquisitionCost() : BigDecimal.ZERO;

        // 1.3 匯總計算毛利潤
        BigDecimal todayGrossProfit = todayTotalGmv.subtract(totalRefund).subtract(totalAcqCost);
        boolean isGrossProfitNegative = todayGrossProfit != null && todayGrossProfit.compareTo(BigDecimal.ZERO) < 0;

        // ================= 2. 昨日總營收 & 漲跌幅計算 =================
        DailyBusinessReport yesterdayReport = dailyReportRepo.findByReportDate(yesterday).orElse(null);
        BigDecimal yesterdayTotalGmv = (yesterdayReport != null && yesterdayReport.getTotalGmv() != null) ? yesterdayReport.getTotalGmv() : BigDecimal.ZERO;

        String gmvTrendPercent = "0.00";
        if (yesterdayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal diff = todayTotalGmv.subtract(yesterdayTotalGmv);
            BigDecimal ratio = diff.divide(yesterdayTotalGmv, 4, RoundingMode.HALF_UP);
            gmvTrendPercent = ratio.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP).toPlainString();
        } else if (todayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            gmvTrendPercent = "100.00";
        }

        // ================= 3. 獲取各門店今日營收明細 (保留，用於前端門店列表展示) =================
        List<StoreDailyReport> storeReports = storeReportRepo.findByReportDateWithStore(today);

        // ================= 4. 今日訂單量統計 =================
        long onlineOrders = orderRepo.countTodayOnlineOrders(startOfDay, endOfDay);
        long offlineOrders = orderRepo.countTodayOfflineOrders(startOfDay, endOfDay);
        long totalOrders = onlineOrders + offlineOrders;

        // ================= 5. 今日新增出售申請統計 =================
        // 【核心修改】：總數直接從 DailyBusinessReport 獲取
        int totalNewApps = (todayReport != null && todayReport.getNewSellApplications() != null)
                ? todayReport.getNewSellApplications() : 0;

        // 為了前端「查看門店明細」彈窗，依然構建 newAppsByStore 列表
        List<OfflineStore> allStores = offlineStoreRepository.findAll();
        List<Map<String, Object>> newAppsByStore = new ArrayList<>();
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
        }
        newAppsByStore.sort((a, b) -> Long.compare((long) b.get("count"), (long) a.get("count")));

        // ================= 6. 待鑑定申請數 =================
        long pendingAppraisals = sellApplicationRepository.countByStatus(SellApplication.ApplicationStatus.PENDING);

        // ================= 6.1 待鑑定申請明細 (按門店分組) =================
        List<Map<String, Object>> pendingAppsByStore = new ArrayList<>();
        for (OfflineStore store : allStores) {
            long count = sellApplicationRepository.countByStatusAndStoreId(
                    SellApplication.ApplicationStatus.PENDING,
                    String.valueOf(store.getStoreId())
            );

            if (count <= 0) continue;

            Map<String, Object> map = new HashMap<>();
            map.put("storeId", store.getStoreId());
            map.put("storeName", store.getName());
            map.put("isActive", store.getIsActive());
            map.put("count", count);

            pendingAppsByStore.add(map);
        }
        pendingAppsByStore.sort((a, b) -> Long.compare((long) b.get("count"), (long) a.get("count")));


        // ================= 7. 今日訂單渠道明細 (件數來源 = 每日業務報表) =================
        // 【核心修改】：不再實時 JOIN order_item 統計，改讀報表字段，
        // 線上看 DailyBusinessReport.onlineItemsSold，門店看 StoreDailyReport.storeItemsSold
        List<Map<String, Object>> orderDetailsByChannel = new ArrayList<>();
        long totalItemsSold = 0L;
        long totalPaidOrders = 0L;

        // 1) 線上商城 —— 數據源：全平台每日報表
        int onlineItemsSold = (todayReport != null && todayReport.getOnlineItemsSold() != null)
                ? todayReport.getOnlineItemsSold() : 0;
        long onlineOrderCount = (todayReport != null && todayReport.getOnlineOrders() != null)
                ? todayReport.getOnlineOrders().longValue() : 0L;
        if (onlineItemsSold > 0 || onlineOrderCount > 0) {
            Map<String, Object> onlineMap = new HashMap<>();
            onlineMap.put("channelName", "线上商城");
            onlineMap.put("itemCount", (long) onlineItemsSold);
            onlineMap.put("orderCount", onlineOrderCount);
            orderDetailsByChannel.add(onlineMap);
            totalItemsSold += onlineItemsSold;
            totalPaidOrders += onlineOrderCount;
        }

        // 2) 線下門店 —— 數據源：門店每日報表 storeItemsSold / storeOrders
        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                int itemsSold = (report.getStoreItemsSold() != null) ? report.getStoreItemsSold() : 0;
                int orders = (report.getStoreOrders() != null) ? report.getStoreOrders() : 0;
                if (itemsSold <= 0 && orders <= 0) continue;   // 掛零門店跳過

                Map<String, Object> map = new HashMap<>();
                map.put("channelName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                map.put("itemCount", (long) itemsSold);
                map.put("orderCount", (long) orders);
                orderDetailsByChannel.add(map);

                totalItemsSold += itemsSold;
                totalPaidOrders += orders;
            }
        }

        // 排序：线上商城置頂，其餘按件數降序（與原邏輯一致）
        orderDetailsByChannel.sort((a, b) -> {
            if ("线上商城".equals(a.get("channelName"))) return -1;
            if ("线上商城".equals(b.get("channelName"))) return 1;
            return Long.compare((long) b.get("itemCount"), (long) a.get("itemCount"));
        });

        // ================= 7.5 今日收購成本渠道明細 (修復版) =================
        List<Map<String, Object>> acquisitionCostDetailsByChannel = new ArrayList<>();
        BigDecimal totalAcqCostForModal = BigDecimal.ZERO;

        // A. 線上總倉收購成本 (保持不變)
        if (onlineAcqCost.compareTo(BigDecimal.ZERO) > 0) {
            Map<String, Object> onlineMap = new HashMap<>();
            onlineMap.put("channelName", "線上總倉");
            onlineMap.put("acquisitionCost", onlineAcqCost);
            onlineMap.put("c2bCost", BigDecimal.ZERO); // 線上默認為0
            onlineMap.put("b2bCost", onlineAcqCost);   // 線上視為B2B採購
            onlineMap.put("orderCount", 0);
            acquisitionCostDetailsByChannel.add(onlineMap);
            totalAcqCostForModal = totalAcqCostForModal.add(onlineAcqCost);
        }

        // B. 線下門店收購成本 (★ 核心修復：精確拆分 C2B 與 B2B)
        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                // 1. 獲取總成本
                BigDecimal storeTotalAcqCost = report.getStoreTotalAcquisitionCost() != null
                        ? report.getStoreTotalAcquisitionCost() : BigDecimal.ZERO;

                // 2. 【關鍵】獲取拆分後的 C2B (散客出售) 和 B2B (供應商採購)
                // 請務必確認 StoreDailyReport 實體類中有這兩個 getter 方法！
                BigDecimal c2bCost = report.getStoreC2bAcquisitionCost() != null
                        ? report.getStoreC2bAcquisitionCost() : BigDecimal.ZERO;

                BigDecimal b2bCost = report.getStorePurchaseCost() != null
                        ? report.getStorePurchaseCost() : BigDecimal.ZERO;

                // 【調試用】如果這裡打印出來都是 0，說明你的 Service 層沒有往數據庫寫入這兩個字段的值
                System.out.println("門店: " + report.getStore().getName() +
                        " | C2B: " + c2bCost +
                        " | B2B: " + b2bCost +
                        " | Total: " + storeTotalAcqCost);

                // 只要總成本大於 0 就顯示該門店
                if (storeTotalAcqCost.compareTo(BigDecimal.ZERO) > 0) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("channelName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                    map.put("acquisitionCost", storeTotalAcqCost);

                    // 【修復點】確保 Key 的名稱與前端完全一致，且值不為 null
                    map.put("c2bCost", c2bCost);
                    map.put("b2bCost", b2bCost);
                    map.put("orderCount", 0);

                    acquisitionCostDetailsByChannel.add(map);
                    totalAcqCostForModal = totalAcqCostForModal.add(storeTotalAcqCost);
                }
            }
        }

        // 排序邏輯：線上總倉置頂，其餘按總金額降序
        acquisitionCostDetailsByChannel.sort((a, b) -> {
            if ("線上總倉".equals(a.get("channelName"))) return -1;
            if ("線上總倉".equals(b.get("channelName"))) return 1;
            return ((BigDecimal) b.get("acquisitionCost")).compareTo((BigDecimal) a.get("acquisitionCost"));
        });

        model.addAttribute("acquisitionCostDetailsByChannel", acquisitionCostDetailsByChannel);
        model.addAttribute("totalAcqCostForModal", totalAcqCostForModal);

        // ================= 8. 退款比率與門店退款明細 (深度優化版) =================
        String refundRatio = "0.00";
        if (todayTotalGmv.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal ratio = totalRefund.divide(todayTotalGmv, 4, RoundingMode.HALF_UP).multiply(new BigDecimal("100"));
            refundRatio = ratio.setScale(2, RoundingMode.HALF_UP).toPlainString();
        }

        // 【新增】構建包含線上和線下的完整退款明細列表
        List<Map<String, Object>> fullRefundDetails = new ArrayList<>();
        BigDecimal totalRefundAmountForModal = BigDecimal.ZERO;
        int totalRefundCountForModal = 0;

        // ★ 新增：用於存儲合計值的變量
        BigDecimal totalPureRefundForModal = BigDecimal.ZERO;
        BigDecimal totalExchangeDeductionForModal = BigDecimal.ZERO;

        // A. 添加線上總倉退款數據 (使用報表精確字段)
        if (onlineRefund.compareTo(BigDecimal.ZERO) > 0) {
            Map<String, Object> onlineMap = new HashMap<>();
            onlineMap.put("storeName", "線上總倉");
            onlineMap.put("isActive", true);

            // 核心指標拆分
            onlineMap.put("refundAmount", onlineRefund);

            BigDecimal pureRefund = todayReport.getOnlinePureRefundAmount() != null ? todayReport.getOnlinePureRefundAmount() : BigDecimal.ZERO;
            BigDecimal exchangeDeduct = todayReport.getOnlineExchangeDeductionAmount() != null ? todayReport.getOnlineExchangeDeductionAmount() : BigDecimal.ZERO;

            onlineMap.put("pureRefundAmount", pureRefund);
            onlineMap.put("exchangeDeductionAmount", exchangeDeduct);

            // 線上現在有準確的件數了
            Integer onlineCount = todayReport.getOnlineRefundCount() != null ? todayReport.getOnlineRefundCount() : 0;
            onlineMap.put("refundCount", onlineCount);

            fullRefundDetails.add(onlineMap);
            totalRefundAmountForModal = totalRefundAmountForModal.add(onlineRefund);
            totalRefundCountForModal += onlineCount;

            // ★ 累加合計
            totalPureRefundForModal = totalPureRefundForModal.add(pureRefund);
            totalExchangeDeductionForModal = totalExchangeDeductionForModal.add(exchangeDeduct);
        }

        // B. 添加線下門店退款數據 (同樣進行三維拆分)
        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                BigDecimal refundAmt = report.getStoreRefundAmount() != null ? report.getStoreRefundAmount() : BigDecimal.ZERO;
                BigDecimal pureRefundAmt = report.getStorePureRefundAmount() != null ? report.getStorePureRefundAmount() : BigDecimal.ZERO;
                BigDecimal exchangeDeductAmt = report.getStoreExchangeDeductionAmount() != null ? report.getStoreExchangeDeductionAmount() : BigDecimal.ZERO;
                Integer refundCnt = report.getStoreRefundCount() != null ? report.getStoreRefundCount() : 0;

                if (refundAmt.compareTo(BigDecimal.ZERO) > 0 || refundCnt > 0) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("storeName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                    map.put("isActive", report.getStore() != null ? report.getStore().getIsActive() : true);

                    // 傳遞細分數據給前端
                    map.put("refundAmount", refundAmt);           // 總賬面退款
                    map.put("pureRefundAmount", pureRefundAmt);   // 實際退還給顧客的現金
                    map.put("exchangeDeductionAmount", exchangeDeductAmt); // 換貨時舊錶抵扣的金額
                    map.put("refundCount", refundCnt);            // 退貨/換貨總件數

                    fullRefundDetails.add(map);
                    totalRefundAmountForModal = totalRefundAmountForModal.add(refundAmt);
                    totalRefundCountForModal += refundCnt;

                    // ★ 累加合計
                    totalPureRefundForModal = totalPureRefundForModal.add(pureRefundAmt);
                    totalExchangeDeductionForModal = totalExchangeDeductionForModal.add(exchangeDeductAmt);
                }
            }
        }

        // 排序邏輯保持不變.
        fullRefundDetails.sort((a, b) -> {
            if ("線上總倉".equals(a.get("storeName"))) return -1;
            if ("線上總倉".equals(b.get("storeName"))) return 1;
            return ((BigDecimal) b.get("refundAmount")).compareTo((BigDecimal) a.get("refundAmount"));
        });


        // ================= 9. 今日新增用戶數 與昨日漲跌幅 =================
        // 【核心修改】：直接從 DailyBusinessReport 獲取，移除 userRepository 的查詢
        int todayNewUsers = (todayReport != null && todayReport.getNewUsers() != null)
                ? todayReport.getNewUsers() : 0;
        int yesterdayNewUsers = (yesterdayReport != null && yesterdayReport.getNewUsers() != null)
                ? yesterdayReport.getNewUsers() : 0;

        String registrationConversionRate = "0.00";
        if (yesterdayNewUsers > 0) {
            BigDecimal diff = BigDecimal.valueOf(todayNewUsers - yesterdayNewUsers);
            BigDecimal ratio = diff.divide(BigDecimal.valueOf(yesterdayNewUsers), 4, RoundingMode.HALF_UP);
            registrationConversionRate = ratio.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP).toPlainString();
        } else if (todayNewUsers > 0) {
            registrationConversionRate = "100.00";
        }

        // ================= 10. 統一傳遞數據到前端 (Model) =================
        // 10.1 營收與利潤核心指標
        model.addAttribute("todayTotalGmv", todayTotalGmv);
        model.addAttribute("todayGrossProfit", todayGrossProfit);
        model.addAttribute("isGrossProfitNegative", isGrossProfitNegative);
        model.addAttribute("gmvTrendPercent", gmvTrendPercent);

        // 前端模板需要的線上/線下拆分數據
        model.addAttribute("onlineGmvToday", onlineGmv);
        model.addAttribute("offlineGmvToday", offlineGmv);

        model.addAttribute("storeReports", storeReports);
        model.addAttribute("todayRefundAmount", totalRefund);
        model.addAttribute("refundRatio", refundRatio);
        model.addAttribute("refundRatioValue", Double.parseDouble(refundRatio));
        // model.addAttribute("refundDetailsByStore", refundDetailsByStore);
        model.addAttribute("fullRefundDetails", fullRefundDetails);
        model.addAttribute("totalRefundAmountForModal", totalRefundAmountForModal);
        model.addAttribute("totalRefundCountForModal", totalRefundCountForModal);
        model.addAttribute("totalRefundAmountForModal", totalRefundAmountForModal);
        model.addAttribute("totalRefundCountForModal", totalRefundCountForModal);
        model.addAttribute("totalPureRefundForModal", totalPureRefundForModal);
        model.addAttribute("totalExchangeDeductionForModal", totalExchangeDeductionForModal);

        // 10.2 財務明細 Modal 數據
        model.addAttribute("onlineRefund", onlineRefund);
        model.addAttribute("onlineAcqCost", onlineAcqCost);
        model.addAttribute("offlineRefund", offlineRefund);
        model.addAttribute("offlineAcqCost", offlineAcqCost);
        model.addAttribute("showProfitDetailBtn", todayTotalGmv.compareTo(todayGrossProfit) != 0);
        model.addAttribute("todayAcquisitionCost", totalAcqCost);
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

        // 10.5 收購成本明細 Modal 數據
        model.addAttribute("acquisitionCostDetailsByChannel", acquisitionCostDetailsByChannel);
        model.addAttribute("totalAcqCostForModal", totalAcqCostForModal);

        // 10.6 新增用戶數數據
        model.addAttribute("todayNewUsers", todayNewUsers);
        model.addAttribute("registrationConversionRate", registrationConversionRate);

        return "admin/admin-dashboard";
    }

    /**
     * API: 獲取營收圖表數據（支持對比模式 + 單線模式）
     */
    @GetMapping("/api/dashboard/revenue-comparison")
    @ResponseBody
    public ResponseEntity<?> getRevenueComparison(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate endDate,
            @org.springframework.web.bind.annotation.RequestParam String mode,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long storeId1,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long storeId2
    ) {
        // 1. 連續日期序列
        List<LocalDate> dateList = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) dateList.add(d);
        List<String> dateLabels = dateList.stream().map(LocalDate::toString).toList();

        List<Map<String, Object>> seriesList = new ArrayList<>();

        try {
            switch (mode) {

                // 【新增】全平台總營收模式
                case "ALL": {
                    Map<LocalDate, BigDecimal> totalGmvMap = colMap(
                            mapByDate(dailyReportRepo.findDailyTotalGmvBetween(startDate, endDate)),
                            1 // 假設返回的 Object[] 中索引 1 是 total_gmv
                    );
                    seriesList.add(buildSeries("全平台總營收", dateList, totalGmvMap));
                    break;
                }
                // ===== 對比模式（雙線）=====
                case "ONLINE_VS_OFFLINE": {
                    Map<LocalDate, Object[]> m = mapByDate(dailyReportRepo.findDailyRevenueBetween(startDate, endDate));
                    seriesList.add(buildSeries("線上總倉", dateList, colMap(m, 1)));
                    seriesList.add(buildSeries("線下門店 (合計)", dateList, colMap(m, 2)));
                    break;
                }
                case "ONLINE_VS_STORE": {
                    if (storeId1 == null) return badStore();
                    Map<LocalDate, Object[]> m = mapByDate(dailyReportRepo.findDailyRevenueBetween(startDate, endDate));
                    Map<LocalDate, BigDecimal> s1 = colMap(mapByDate(storeReportRepo.findStoreDailyRevenueBetween(storeId1, startDate, endDate)), 1);
                    seriesList.add(buildSeries("線上總倉", dateList, colMap(m, 1)));
                    seriesList.add(buildSeries(storeName(storeId1), dateList, s1));
                    break;
                }
                case "STORE_VS_STORE": {
                    if (storeId1 == null || storeId2 == null) return badStore();
                    Map<LocalDate, BigDecimal> s1 = colMap(mapByDate(storeReportRepo.findStoreDailyRevenueBetween(storeId1, startDate, endDate)), 1);
                    Map<LocalDate, BigDecimal> s2 = colMap(mapByDate(storeReportRepo.findStoreDailyRevenueBetween(storeId2, startDate, endDate)), 1);
                    seriesList.add(buildSeries(storeName(storeId1), dateList, s1));
                    seriesList.add(buildSeries(storeName(storeId2), dateList, s2));
                    break;
                }

                // ===== 單線模式（非對比）=====
                case "ONLINE_ONLY": {
                    Map<LocalDate, Object[]> m = mapByDate(dailyReportRepo.findDailyRevenueBetween(startDate, endDate));
                    seriesList.add(buildSeries("線上總倉", dateList, colMap(m, 1)));
                    break;
                }
                case "OFFLINE_ONLY": {
                    Map<LocalDate, Object[]> m = mapByDate(dailyReportRepo.findDailyRevenueBetween(startDate, endDate));
                    seriesList.add(buildSeries("線下門店 (合計)", dateList, colMap(m, 2)));
                    break;
                }
                case "STORE_ONLY": {
                    if (storeId1 == null) return badStore();
                    Map<LocalDate, BigDecimal> s1 = colMap(mapByDate(storeReportRepo.findStoreDailyRevenueBetween(storeId1, startDate, endDate)), 1);
                    seriesList.add(buildSeries(storeName(storeId1), dateList, s1));
                    break;
                }
                default:
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "未知的對比模式: " + mode));
            }
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("dates", dateLabels);
        response.put("series", seriesList);   // ★ 動態數組，單線=1個元素，對比=2個
        return ResponseEntity.ok(response);
    }

    // ===== private helpers（加在 Controller 類內）=====
    private Map<LocalDate, Object[]> mapByDate(List<Object[]> rows) {
        Map<LocalDate, Object[]> map = new HashMap<>();
        for (Object[] row : rows) map.put((LocalDate) row[0], row);
        return map;
    }

    private Map<LocalDate, BigDecimal> colMap(Map<LocalDate, Object[]> rows, int col) {
        Map<LocalDate, BigDecimal> map = new HashMap<>();
        rows.forEach((d, row) -> map.put(d, row[col] != null ? (BigDecimal) row[col] : BigDecimal.ZERO));
        return map;
    }

    private Map<String, Object> buildSeries(String name, List<LocalDate> dates, Map<LocalDate, BigDecimal> valMap) {
        List<BigDecimal> data = new ArrayList<>();
        for (LocalDate d : dates) data.add(valMap.getOrDefault(d, BigDecimal.ZERO));
        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("data", data);
        return s;
    }

    private String storeName(Long id) {
        return offlineStoreRepository.findById(id).map(OfflineStore::getName).orElse("指定門店");
    }

    private ResponseEntity<?> badStore() {
        return ResponseEntity.badRequest().body(Map.of("success", false, "message", "請選擇有效的門店"));
    }

    @GetMapping("/api/dashboard/sell-applications-trend")
    @ResponseBody
    public ResponseEntity<?> getSellApplicationsTrend(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate endDate,
            // 收前端傳來的門店 ID 列表 (可選)
            @org.springframework.web.bind.annotation.RequestParam(required = false) List<Long> storeIds
    ) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "日期範圍無效"));
        }

        try {
            // 1. 生成連續日期序列 (X 軸)
            List<String> dates = new ArrayList<>();
            LocalDate curr = startDate;
            while (!curr.isAfter(endDate)) {
                dates.add(curr.toString());
                curr = curr.plusDays(1);
            }

            List<Map<String, Object>> seriesList = new ArrayList<>();

            // ==========================================
            // Series 1: 全平台總計 (基準線)
            // ==========================================
            List<Object[]> rawData = dailyReportRepo.findDailySellApplicationsBetween(startDate, endDate);
            Map<LocalDate, Integer> globalDataMap = new HashMap<>();
            for (Object[] row : rawData) {
                globalDataMap.put((LocalDate) row[0], (Integer) row[1]);
            }
            List<Integer> globalCounts = new ArrayList<>();
            for (String d : dates) {
                globalCounts.add(globalDataMap.getOrDefault(LocalDate.parse(d), 0));
            }

            Map<String, Object> globalSeries = new HashMap<>();
            globalSeries.put("name", "全平台總計");
            globalSeries.put("data", globalCounts);
            globalSeries.put("type", "total"); // 標記為總計，前端用於特殊樣式
            seriesList.add(globalSeries);

            // ==========================================
            // Series 2+: 指定門店對比 (如果前端傳了 storeIds)
            // ==========================================
            if (storeIds != null && !storeIds.isEmpty()) {
                // 將 Long 轉為 String (因為 SellApplication.storeId 是 String 類型)
                List<String> strStoreIds = storeIds.stream().map(String::valueOf).collect(Collectors.toList());

                // 查詢數據庫 (注意結束時間要 +1 天)
                LocalDateTime startDt = startDate.atStartOfDay();
                LocalDateTime endDt = endDate.plusDays(1).atStartOfDay();

                List<Object[]> storeRawData = sellApplicationRepository.findDailyCountsByStoreIds(strStoreIds, startDt, endDt);

                // 構建 Map: storeId -> (date -> count)
                Map<String, Map<LocalDate, Integer>> storeDataMap = new HashMap<>();
                for (Object[] row : storeRawData) {
                    String sId = (String) row[0];

                    // 【修復】安全地將 java.sql.Date 轉換為 java.time.LocalDate
                    Object dateObj = row[1];
                    LocalDate date;
                    if (dateObj instanceof java.sql.Date) {
                        // 使用 toLocalDate() 而不是 toInstant()
                        date = ((java.sql.Date) dateObj).toLocalDate();
                    } else if (dateObj instanceof LocalDate) {
                        date = (LocalDate) dateObj;
                    } else {
                        // 兜底處理：如果是其他類型，嘗試解析字符串
                        date = LocalDate.parse(dateObj.toString());
                    }

                    Long count = (Long) row[2];
                    storeDataMap.computeIfAbsent(sId, k -> new HashMap<>()).put(date, count.intValue());
                }

                // 遍歷選中的門店，生成 Series
                for (Long sId : storeIds) {
                    String sIdStr = String.valueOf(sId);
                    // 獲取門店名稱
                    String storeName = offlineStoreRepository.findById(sId)
                            .map(OfflineStore::getName)
                            .orElse("未知門店 (ID:" + sIdStr + ")");

                    Map<LocalDate, Integer> sMap = storeDataMap.getOrDefault(sIdStr, new HashMap<>());
                    List<Integer> sCounts = new ArrayList<>();
                    for (String d : dates) {
                        sCounts.add(sMap.getOrDefault(LocalDate.parse(d), 0));
                    }

                    Map<String, Object> storeSeries = new HashMap<>();
                    storeSeries.put("name", storeName);
                    storeSeries.put("data", sCounts);
                    storeSeries.put("type", "store");
                    seriesList.add(storeSeries);
                }
            }

            // 4. 構建響應
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("dates", dates);
            response.put("series", seriesList); // 返回數組

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }
    }

    /**
     * API: 獲取訂單量趨勢圖表數據 (雙軸圖：訂單數 vs 出售件數，支持對比模式)
     * 路徑：/admin/api/dashboard/order-trend
     */
    @GetMapping("/api/dashboard/order-trend")
    @ResponseBody
    public ResponseEntity<?> getOrderTrend(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate endDate,
            @org.springframework.web.bind.annotation.RequestParam String mode, // 對比模式
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long storeId1,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long storeId2
    ) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "日期範圍無效"));
        }

        // 1. 連續日期序列
        List<LocalDate> dateList = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) dateList.add(d);
        List<String> dates = dateList.stream().map(LocalDate::toString).toList();

        // 2. 預先載入全平台日報表 (線上/線下合計共用)
        Map<LocalDate, DailyBusinessReport> dailyMap = new HashMap<>();
        boolean needDaily = !"STORE_VS_STORE".equals(mode) && !"STORE_ONLY".equals(mode);
        if (needDaily) {
            dailyMap = dailyReportRepo.findByReportDateBetween(startDate, endDate).stream()
                    .collect(Collectors.toMap(DailyBusinessReport::getReportDate, r -> r));
        }

        List<Map<String, Object>> seriesList = new ArrayList<>();

        try {
            switch (mode) {
                case "ALL":
                    seriesList.add(buildTotalSeries("全平臺總計", dateList, dailyMap));
                    break;
                case "ONLINE_VS_OFFLINE":
                    seriesList.add(buildDailySeries("線上總倉", dateList, dailyMap, true));
                    seriesList.add(buildDailySeries("線下門店 (合計)", dateList, dailyMap, false));
                    break;
                case "ONLINE_VS_STORE":
                    if (storeId1 == null) return badStore();
                    seriesList.add(buildDailySeries("線上總倉", dateList, dailyMap, true));
                    seriesList.add(buildStoreSeries(storeName(storeId1), storeId1, dateList, startDate, endDate));
                    break;
                case "STORE_VS_STORE":
                    if (storeId1 == null || storeId2 == null) return badStore();
                    seriesList.add(buildStoreSeries(storeName(storeId1), storeId1, dateList, startDate, endDate));
                    seriesList.add(buildStoreSeries(storeName(storeId2), storeId2, dateList, startDate, endDate));
                    break;
                case "ONLINE_ONLY":
                    seriesList.add(buildDailySeries("線上總倉", dateList, dailyMap, true));
                    break;
                case "OFFLINE_ONLY":
                    seriesList.add(buildDailySeries("線下門店 (合計)", dateList, dailyMap, false));
                    break;
                case "STORE_ONLY":
                    if (storeId1 == null) return badStore();
                    seriesList.add(buildStoreSeries(storeName(storeId1), storeId1, dateList, startDate, endDate));
                    break;
                default:
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "未知的對比模式: " + mode));
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("dates", dates);
        response.put("series", seriesList); // 每個元素: {name, orderCounts, itemCounts}
        return ResponseEntity.ok(response);
    }

    /**
     * 構建全平臺訂單量 Series (使用 total_orders 和 total_items_sold)
     */
    private Map<String, Object> buildTotalSeries(String name, List<LocalDate> dates, Map<LocalDate, DailyBusinessReport> dailyMap) {
        List<Integer> orderCounts = new ArrayList<>();
        List<Integer> itemCounts = new ArrayList<>();

        for (LocalDate d : dates) {
            DailyBusinessReport r = dailyMap.getOrDefault(d, new DailyBusinessReport());
            // 使用 total 字段
            Integer o = r.getTotalOrders();
            Integer i = r.getTotalItemsSold();

            orderCounts.add(o != null ? o : 0);
            itemCounts.add(i != null ? i : 0);
        }

        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("orderCounts", orderCounts);
        s.put("itemCounts", itemCounts);
        return s;
    }

    // ===== 私有 helper =====
    private Map<String, Object> buildDailySeries(String name, List<LocalDate> dates,
                                                 Map<LocalDate, DailyBusinessReport> dailyMap, boolean isOnline) {
        List<Integer> orderCounts = new ArrayList<>();
        List<Integer> itemCounts = new ArrayList<>();
        for (LocalDate d : dates) {
            DailyBusinessReport r = dailyMap.getOrDefault(d, new DailyBusinessReport());
            Integer o = isOnline ? r.getOnlineOrders() : r.getOfflineOrders();
            Integer i = isOnline ? r.getOnlineItemsSold() : r.getOfflineItemsSold();
            orderCounts.add(o != null ? o : 0);
            itemCounts.add(i != null ? i : 0);
        }
        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("orderCounts", orderCounts);
        s.put("itemCounts", itemCounts);
        return s;
    }

    private Map<String, Object> buildStoreSeries(String name, Long storeId, List<LocalDate> dates,
                                                 LocalDate start, LocalDate end) {
        Map<LocalDate, StoreDailyReport> map = storeReportRepo
                .findByStore_StoreIdAndReportDateBetween(storeId, start, end).stream()
                .collect(Collectors.toMap(StoreDailyReport::getReportDate, r -> r));
        List<Integer> orderCounts = new ArrayList<>();
        List<Integer> itemCounts = new ArrayList<>();
        for (LocalDate d : dates) {
            StoreDailyReport r = map.getOrDefault(d, new StoreDailyReport());
            Integer o = r.getStoreOrders();
            Integer i = r.getStoreItemsSold();
            orderCounts.add(o != null ? o : 0);
            itemCounts.add(i != null ? i : 0);
        }
        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("orderCounts", orderCounts);
        s.put("itemCounts", itemCounts);
        return s;
    }

    /**
     * API: 獲取售後退款趨勢數據 (雙Y軸版：金額 + 件數)
     * 支持模式: ONLINE_ONLY, OFFLINE_ONLY, TOTAL_ONLY, ONLINE_VS_OFFLINE, STORE_ONLY, STORES_COMPARE
     */
    @GetMapping("/api/dashboard/refund-trend")
    @ResponseBody
    public ResponseEntity<?> getRefundTrend(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @org.springframework.web.bind.annotation.RequestParam LocalDate endDate,
            @org.springframework.web.bind.annotation.RequestParam String mode, // ONLINE_ONLY, OFFLINE_ONLY, TOTAL_ONLY, ONLINE_VS_OFFLINE, STORE_ONLY, STORES_COMPARE
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long storeId, // 指定門店ID，僅當 mode=STORE_ONLY 時生效
            @org.springframework.web.bind.annotation.RequestParam(required = false) List<Long> storeIds, // 【新增】支持多店 ID 列表，僅當 mode=STORES_COMPARE 時生效
            @org.springframework.web.bind.annotation.RequestParam(required = false, defaultValue = "store_refund_amount") String metric // 【新增】支持指標選擇，僅當 mode=STORES_COMPARE 時生效
    ) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "日期範圍無效"));
        }

        try {
            // 1. 構建連續日期標籤序列 (X軸)，確保前端圖表不會斷層
            List<String> dates = new ArrayList<>();
            LocalDate curr = startDate;
            while (!curr.isAfter(endDate)) {
                dates.add(curr.toString());
                curr = curr.plusDays(1);
            }

            List<Map<String, Object>> seriesList = new ArrayList<>();

            // ==========================================
            // 【新增場景 C】: 多店指標對比 (STORES_COMPARE)
            // ==========================================
            if ("STORES_COMPARE".equals(mode)) {
                if (storeIds == null || storeIds.isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "多店對比模式必須提供至少一個 storeId"));
                }

                // 2. 批量查詢這些門店在日期範圍內的報表
                // 為了性能，我們一次性查出所有相關門店的數據，然後在內存中分組
                List<StoreDailyReport> allStoreReports = storeReportRepo.findByStore_StoreIdInAndReportDateBetween(storeIds, startDate, endDate);

                // 將數據轉換為 Map: StoreId -> (Date -> Report)
                Map<Long, Map<LocalDate, StoreDailyReport>> storeDataMap = new HashMap<>();
                for (StoreDailyReport report : allStoreReports) {
                    Long sId = report.getStore().getStoreId();
                    storeDataMap.computeIfAbsent(sId, k -> new HashMap<>()).put(report.getReportDate(), report);
                }

                // 獲取門店名稱映射 (用於圖例 Legend)
                // 注意：請確保你的 Controller 或 Service 中已注入 OfflineStoreRepository
                List<OfflineStore> stores = offlineStoreRepository.findAllById(storeIds);
                Map<Long, String> storeNameMap = stores.stream()
                        .collect(Collectors.toMap(OfflineStore::getStoreId, OfflineStore::getName));

                // 3. 根據選擇的 metric 構建 Series
                for (Long storeIdParam : storeIds) {
                    String storeName = storeNameMap.getOrDefault(storeIdParam, "門店 ID:" + storeIdParam);

                    // 定義提取器，根據 metric 選擇從 StoreDailyReport 中獲取哪個字段
                    java.util.function.Function<StoreDailyReport, Number> valueExtractor;
                    String seriesNamePrefix = "";

                    switch (metric) {
                        case "store_pure_refund_amount":
                            valueExtractor = r -> r.getStorePureRefundAmount() != null ? r.getStorePureRefundAmount() : BigDecimal.ZERO;
                            seriesNamePrefix = "純現金退款 ";
                            break;
                        case "store_exchange_deduction_amount":
                            valueExtractor = r -> r.getStoreExchangeDeductionAmount() != null ? r.getStoreExchangeDeductionAmount() : BigDecimal.ZERO;
                            seriesNamePrefix = "換貨抵扣 ";
                            break;
                        case "store_refund_count":
                            valueExtractor = r -> r.getStoreRefundCount() != null ? r.getStoreRefundCount() : 0;
                            seriesNamePrefix = "退/換貨件數 ";
                            break;
                        case "store_refund_amount":
                        default:
                            valueExtractor = r -> r.getStoreRefundAmount() != null ? r.getStoreRefundAmount() : BigDecimal.ZERO;
                            seriesNamePrefix = "總退款金額 ";
                            break;
                    }

                    // 構建該門店的數據序列
                    List<Number> dataValues = dates.stream().map(d -> {
                        Map<LocalDate, StoreDailyReport> dateMap = storeDataMap.get(storeIdParam);
                        if (dateMap == null) return 0;
                        StoreDailyReport r = dateMap.get(LocalDate.parse(d));
                        return (r != null) ? valueExtractor.apply(r) : 0;
                    }).collect(Collectors.toList());

                    // 構建 Series 對象
                    // 為了兼容現有的 buildSeries 簽名 (它期望 amounts 和 counts)
                    // 如果指標是件數，我們將 data 放入 countData 位置；如果是金額，放入 data 位置

                    Map<String, Object> singleStoreSeries;
                    if ("store_refund_count".equals(metric)) {
                        // 【修正點】：這裡必須是 List<BigDecimal>，且內容要是 BigDecimal.ZERO
                        List<BigDecimal> zeroAmounts = new ArrayList<>(Collections.nCopies(dates.size(), BigDecimal.ZERO));

                        // 將數據轉換為 Integer (因為件數通常是整數)
                        List<Integer> intDataValues = dataValues.stream()
                                .map(n -> n instanceof Integer ? (Integer) n : ((BigDecimal) n).intValue())
                                .collect(Collectors.toList());

                        // 調用 buildSeries(name, dates, amounts(BigDecimal), counts(Integer))
                        singleStoreSeries = buildSeries(seriesNamePrefix + storeName, dates, zeroAmounts, intDataValues);
                    } else {
                        // 如果是金額
                        List<Integer> zeroCounts = new ArrayList<>(Collections.nCopies(dates.size(), 0));
                        // 注意：這裡需要將 List<Number> 轉為 List<BigDecimal> 以匹配 buildSeries 簽名
                        List<BigDecimal> bigDecimalDataValues = dataValues.stream().map(n -> n instanceof BigDecimal ? (BigDecimal) n : new BigDecimal(n.toString())).collect(Collectors.toList());
                        singleStoreSeries = buildSeries(seriesNamePrefix + storeName, dates, bigDecimalDataValues, zeroCounts);
                    }

                    seriesList.add(singleStoreSeries);
                }
            }
            // ==========================================
            // 場景 A: 指定線下門店 (STORE_ONLY)
            // ==========================================
            else if ("STORE_ONLY".equals(mode)) {
                if (storeId == null) {
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "STORE_ONLY 模式必須提供 storeId 參數"));
                }

                // 【性能優化】：一次性查出該門店在日期範圍內的所有報表，避免循環查庫
                List<StoreDailyReport> storeReports = storeReportRepo.findByStore_StoreIdAndReportDateBetween(storeId, startDate, endDate);
                Map<LocalDate, StoreDailyReport> storeReportMap = storeReports.stream()
                        .collect(Collectors.toMap(StoreDailyReport::getReportDate, r -> r));

                // 輔助函數：提取指定門店的退款金額
                java.util.function.Function<LocalDate, BigDecimal> getStoreAmount = (date) -> {
                    StoreDailyReport r = storeReportMap.get(date);
                    return (r != null && r.getStoreRefundAmount() != null) ? r.getStoreRefundAmount() : BigDecimal.ZERO;
                };
                // 輔助函數：提取指定門店的純現金退款
                java.util.function.Function<LocalDate, BigDecimal> getStorePureAmount = (date) -> {
                    StoreDailyReport r = storeReportMap.get(date);
                    return (r != null && r.getStorePureRefundAmount() != null) ? r.getStorePureRefundAmount() : BigDecimal.ZERO;
                };
                // 輔助函數：提取指定門店的換貨抵扣
                java.util.function.Function<LocalDate, BigDecimal> getStoreExchangeAmount = (date) -> {
                    StoreDailyReport r = storeReportMap.get(date);
                    return (r != null && r.getStoreExchangeDeductionAmount() != null) ? r.getStoreExchangeDeductionAmount() : BigDecimal.ZERO;
                };
                // 輔助函數：提取指定門店的退款件數
                java.util.function.Function<LocalDate, Integer> getStoreCount = (date) -> {
                    StoreDailyReport r = storeReportMap.get(date);
                    return (r != null && r.getStoreRefundCount() != null) ? r.getStoreRefundCount() : 0;
                };

                // 1. 線下總退款 (主柱狀圖 + 主件數折線)
                List<BigDecimal> storeTotalAmounts = dates.stream().map(d -> getStoreAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                List<Integer> storeCounts = dates.stream().map(d -> getStoreCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                seriesList.add(buildSeries("線下總退款", dates, storeTotalAmounts, storeCounts));

                // 2. 線下純現金退款 (折線圖 - 僅金額，件數設為 0)
                List<BigDecimal> storePureAmounts = dates.stream().map(d -> getStorePureAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                List<Integer> zeroCounts = new ArrayList<>(Collections.nCopies(dates.size(), 0));
                seriesList.add(buildSeries("線下純現金退款", dates, storePureAmounts, zeroCounts));

                // 3. 線下換貨抵扣 (折線圖 - 僅金額，件數設為 0)
                List<BigDecimal> storeExchangeAmounts = dates.stream().map(d -> getStoreExchangeAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                seriesList.add(buildSeries("線下換貨抵扣", dates, storeExchangeAmounts, zeroCounts));

            }
            // ==========================================
            // 場景 B: 平台匯總 / 線上線下對比 (使用 DailyBusinessReport)
            // ==========================================
            else {
                // 查詢全平台每日業務報表
                List<DailyBusinessReport> reports = dailyReportRepo.findByReportDateBetween(startDate, endDate);
                reports.sort(Comparator.comparing(DailyBusinessReport::getReportDate));

                // 轉換為 Map<LocalDate, Report> 以便 O(1) 查找
                Map<LocalDate, DailyBusinessReport> reportMap = reports.stream()
                        .collect(Collectors.toMap(DailyBusinessReport::getReportDate, r -> r));

                // === 輔助函數 A：提取退款金額 ===
                java.util.function.Function<LocalDate, BigDecimal> getOnlineAmount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOnlineRefundAmount() != null) ? r.getOnlineRefundAmount() : BigDecimal.ZERO;
                };
                java.util.function.Function<LocalDate, BigDecimal> getOfflineAmount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOfflineRefundAmount() != null) ? r.getOfflineRefundAmount() : BigDecimal.ZERO;
                };
                java.util.function.Function<LocalDate, BigDecimal> getOfflinePureAmount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOfflinePureRefundAmount() != null) ? r.getOfflinePureRefundAmount() : BigDecimal.ZERO;
                };
                java.util.function.Function<LocalDate, BigDecimal> getOfflineExchangeAmount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOfflineExchangeDeductionAmount() != null) ? r.getOfflineExchangeDeductionAmount() : BigDecimal.ZERO;
                };
                java.util.function.Function<LocalDate, BigDecimal> getTotalAmount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getTotalRefundAmount() != null) ? r.getTotalRefundAmount() : BigDecimal.ZERO;
                };

                // === 輔助函數 B：提取退款件數 ===
                java.util.function.Function<LocalDate, Integer> getOnlineCount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOnlineRefundCount() != null) ? r.getOnlineRefundCount() : 0;
                };
                java.util.function.Function<LocalDate, Integer> getOfflineCount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getOfflineRefundCount() != null) ? r.getOfflineRefundCount() : 0;
                };
                java.util.function.Function<LocalDate, Integer> getTotalCount = (date) -> {
                    DailyBusinessReport r = reportMap.get(date);
                    return (r != null && r.getTotalRefundCount() != null) ? r.getTotalRefundCount() : 0;
                };

                // 4. 根據模式構建 Series
                if ("ONLINE_VS_OFFLINE".equals(mode)) {
                    // --- 線上系列 ---
                    List<BigDecimal> onlineAmounts = dates.stream().map(d -> getOnlineAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> onlineCounts = dates.stream().map(d -> getOnlineCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("線上總退款", dates, onlineAmounts, onlineCounts));

                    // --- 線下系列 ---
                    List<BigDecimal> offlineAmounts = dates.stream().map(d -> getOfflineAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> offlineCounts = dates.stream().map(d -> getOfflineCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("線下總退款", dates, offlineAmounts, offlineCounts));

                } else if ("OFFLINE_ONLY".equals(mode)) {
                    // 【核心修改】線下模式拆分為三個系列，以便前端展示細節

                    // 1. 線下總退款 (主柱狀圖 + 主件數折線)
                    List<BigDecimal> offlineTotalAmounts = dates.stream().map(d -> getOfflineAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> offlineTotalCounts = dates.stream().map(d -> getOfflineCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("線下總退款", dates, offlineTotalAmounts, offlineTotalCounts));

                    // 2. 線下純現金退款 (折線圖 1 - 僅金額，件數設為 0)
                    List<BigDecimal> offlinePureAmounts = dates.stream().map(d -> getOfflinePureAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> zeroCounts = new ArrayList<>(Collections.nCopies(dates.size(), 0));
                    seriesList.add(buildSeries("線下純現金退款", dates, offlinePureAmounts, zeroCounts));

                    // 3. 線下換貨抵扣 (折線圖 2 - 僅金額，件數設為 0)
                    List<BigDecimal> offlineExchangeAmounts = dates.stream().map(d -> getOfflineExchangeAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("線下換貨抵扣", dates, offlineExchangeAmounts, zeroCounts));

                } else if ("ONLINE_ONLY".equals(mode)) {
                    List<BigDecimal> amounts = dates.stream().map(d -> getOnlineAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> counts = dates.stream().map(d -> getOnlineCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("線上總退款", dates, amounts, counts));

                } else { // TOTAL_ONLY or default
                    List<BigDecimal> amounts = dates.stream().map(d -> getTotalAmount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    List<Integer> counts = dates.stream().map(d -> getTotalCount.apply(LocalDate.parse(d))).collect(Collectors.toList());
                    seriesList.add(buildSeries("全平台總退款", dates, amounts, counts));
                }
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("dates", dates);
            response.put("series", seriesList);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }
    }

    /**
     * 構建 Series 對象 (包含金額與件數)
     */
    private Map<String, Object> buildSeries(String name, List<String> dates,
                                            List<BigDecimal> amountData, List<Integer> countData) {
        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("data", amountData);      // 對應左 Y 軸：退款金額 (HK$)
        s.put("countData", countData);  // 對應右 Y 軸：退款件數 (宗)
        return s;
    }

    /**
     * API: 獲取總收購支出趨勢圖表數據
     * 支持模式：ONLINE_ONLY, OFFLINE_ONLY, TOTAL_ONLY, ONLINE_VS_OFFLINE,
     * STORE_C2B_B2B_DETAIL (支持單店/多店聚合), STORES_METRIC_COMPARE (多店單指標對比)
     */
    @GetMapping("/api/dashboard/acquisition-cost-trend")
    @ResponseBody
    public ResponseEntity<?> getAcquisitionCostTrend(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @RequestParam LocalDate endDate,
            @RequestParam String mode,
            //  核心修改：改為接收 List，兼容舊的單店查詢與新的多店對比
            @RequestParam(required = false) List<Long> storeIds,
            //  指標參數，僅在 STORES_METRIC_COMPARE 模式下使用
            @RequestParam(required = false) String metric
    ) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "日期範圍無效"));
        }

        try {
            // 1. 生成連續日期序列 (X軸)
            List<String> dates = new ArrayList<>();
            LocalDate curr = startDate;
            while (!curr.isAfter(endDate)) {
                dates.add(curr.toString());
                curr = curr.plusDays(1);
            }

            // 2. 查詢全平台每日報表 (原有邏輯保持不變)
            List<DailyBusinessReport> reports = dailyReportRepo.findByReportDateBetween(startDate, endDate);
            Map<LocalDate, DailyBusinessReport> reportMap = reports.stream()
                    .collect(Collectors.toMap(DailyBusinessReport::getReportDate, r -> r));

            // ==========================================
            // 【場景 A】門店細節模式 (STORE_C2B_B2B_DETAIL)
            // 邏輯：若傳入 storeIds 則聚合指定門店；若未傳入則聚合所有門店
            // ==========================================
            if ("STORE_C2B_B2B_DETAIL".equals(mode)) {
                List<StoreDailyReport> storeReports;

                if (storeIds != null && !storeIds.isEmpty()) {
                    // 調用 Repository 的按門店列表+日期範圍查詢方法
                    storeReports = storeDailyReportRepository
                            .findByStore_StoreIdInAndReportDateBetween(storeIds, startDate, endDate);
                } else {
                    // 保持原有的全部門店查詢邏輯
                    storeReports = storeDailyReportRepository
                            .findByReportDateBetween(startDate, endDate);
                }

                // 按日期聚合數據 (無論是單店還是多店，這裡都統一用 Map 按日期匯總成一條線)
                Map<LocalDate, StoreDailyReport> aggregatedStoreMap = new HashMap<>();
                for (StoreDailyReport sr : storeReports) {
                    LocalDate d = sr.getReportDate();
                    StoreDailyReport agg = aggregatedStoreMap.computeIfAbsent(d, k -> {
                        StoreDailyReport empty = new StoreDailyReport();
                        empty.setReportDate(k);
                        empty.setStoreC2bAcquisitionCost(BigDecimal.ZERO);
                        empty.setStoreAcceptedSellApplications(0);
                        empty.setStoreC2bAcquiredQuantity(0);
                        empty.setStoreNewSellApplications(0);
                        empty.setStorePurchaseCost(BigDecimal.ZERO);
                        empty.setStoreCompletedPurchaseOrders(0);
                        empty.setStorePurchasedQuantity(0);
                        empty.setStoreTotalAcquisitionCost(BigDecimal.ZERO);
                        empty.setStoreTotalAcquiredQuantity(0);
                        return empty;
                    });

                    // 累加各指標
                    agg.setStoreC2bAcquisitionCost(agg.getStoreC2bAcquisitionCost().add(sr.getStoreC2bAcquisitionCost()));
                    agg.setStoreAcceptedSellApplications(agg.getStoreAcceptedSellApplications() + sr.getStoreAcceptedSellApplications());
                    agg.setStoreC2bAcquiredQuantity(agg.getStoreC2bAcquiredQuantity() + sr.getStoreC2bAcquiredQuantity());
                    agg.setStoreNewSellApplications(agg.getStoreNewSellApplications() + sr.getStoreNewSellApplications());
                    agg.setStorePurchaseCost(agg.getStorePurchaseCost().add(sr.getStorePurchaseCost()));
                    agg.setStoreCompletedPurchaseOrders(agg.getStoreCompletedPurchaseOrders() + sr.getStoreCompletedPurchaseOrders());
                    agg.setStorePurchasedQuantity(agg.getStorePurchasedQuantity() + sr.getStorePurchasedQuantity());
                    agg.setStoreTotalAcquisitionCost(agg.getStoreTotalAcquisitionCost().add(sr.getStoreTotalAcquisitionCost()));
                    agg.setStoreTotalAcquiredQuantity(agg.getStoreTotalAcquiredQuantity() + sr.getStoreTotalAcquiredQuantity());
                }

                List<Map<String, Object>> seriesList = new ArrayList<>();

                // C2B 指標系列
                seriesList.add(buildSeries("C2B 散客收購金額 (HK$)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? r.getStoreC2bAcquisitionCost() : BigDecimal.ZERO;
                        }).collect(Collectors.toList())));

                seriesList.add(buildSeries("C2B 成功採納單數 (筆)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? new BigDecimal(r.getStoreAcceptedSellApplications()) : BigDecimal.ZERO;
                        }).collect(Collectors.toList()), true));

                seriesList.add(buildSeries("C2B 入庫件數 (隻)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? new BigDecimal(r.getStoreC2bAcquiredQuantity()) : BigDecimal.ZERO;
                        }).collect(Collectors.toList()), true));

                seriesList.add(buildSeries("C2B 新增申請數 (潛在客源)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? new BigDecimal(r.getStoreNewSellApplications()) : BigDecimal.ZERO;
                        }).collect(Collectors.toList()), true));

                // B2B 指標系列
                seriesList.add(buildSeries("B2B 供應商採購成本 (HK$)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? r.getStorePurchaseCost() : BigDecimal.ZERO;
                        }).collect(Collectors.toList())));

                seriesList.add(buildSeries("B2B 完成訂單筆數", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? new BigDecimal(r.getStoreCompletedPurchaseOrders()) : BigDecimal.ZERO;
                        }).collect(Collectors.toList()), true));

                seriesList.add(buildSeries("B2B 進貨件數 (隻)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? new BigDecimal(r.getStorePurchasedQuantity()) : BigDecimal.ZERO;
                        }).collect(Collectors.toList()), true));

                // 綜合指標
                seriesList.add(buildSeries("門店總收購成本 (C2B+B2B)", dates,
                        dates.stream().map(d -> {
                            StoreDailyReport r = aggregatedStoreMap.get(LocalDate.parse(d));
                            return r != null ? r.getStoreTotalAcquisitionCost() : BigDecimal.ZERO;
                        }).collect(Collectors.toList())));

                Map<String, Object> response = new HashMap<>();
                response.put("success", true);
                response.put("dates", dates);
                response.put("series", seriesList);
                return ResponseEntity.ok(response);
            }

            // ==========================================
            // 【場景 B】多店單指標對比模式 (STORES_METRIC_COMPARE)
            // 邏輯：必須指定 metric，且至少選擇 2 間門店，返回多條折線
            // ==========================================
            if ("STORES_METRIC_COMPARE".equals(mode)) {
                // ✅ 核心校驗
                if (metric == null || metric.trim().isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "多店對比模式必須指定 metric 參數"));
                }
                if (storeIds == null || storeIds.size() < 2) {
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "多店對比模式必須選擇至少 2 間門店"));
                }

                // 批量查詢指定門店的日報表
                List<StoreDailyReport> allStoreReports = storeDailyReportRepository
                        .findByStore_StoreIdInAndReportDateBetween(storeIds, startDate, endDate);

                // 按門店分組聚合: Map<StoreId, Map<Date, Report>>
                Map<Long, Map<LocalDate, StoreDailyReport>> storeDataMap = new HashMap<>();
                for (StoreDailyReport sr : allStoreReports) {
                    Long sId = sr.getStore().getStoreId();
                    storeDataMap.computeIfAbsent(sId, k -> new HashMap<>()).put(sr.getReportDate(), sr);
                }

                // 獲取門店名稱映射
                List<OfflineStore> stores = offlineStoreRepository.findAllById(storeIds);
                Map<Long, String> storeNameMap = stores.stream()
                        .collect(Collectors.toMap(OfflineStore::getStoreId, OfflineStore::getName));

                // 定義指標提取器 (根據 metric 參數動態選擇字段)
                java.util.function.Function<StoreDailyReport, Number> valueExtractor;
                switch (metric) {
                    case "store_c2b_acquisition_cost":
                        valueExtractor = r -> r.getStoreC2bAcquisitionCost() != null ? r.getStoreC2bAcquisitionCost() : BigDecimal.ZERO;
                        break;
                    case "store_accepted_sell_applications":
                        valueExtractor = r -> r.getStoreAcceptedSellApplications() != null ? r.getStoreAcceptedSellApplications() : 0;
                        break;
                    case "store_c2b_acquired_quantity":
                        valueExtractor = r -> r.getStoreC2bAcquiredQuantity() != null ? r.getStoreC2bAcquiredQuantity() : 0;
                        break;
                    case "store_new_sell_applications":
                        valueExtractor = r -> r.getStoreNewSellApplications() != null ? r.getStoreNewSellApplications() : 0;
                        break;
                    case "store_purchase_cost":
                        valueExtractor = r -> r.getStorePurchaseCost() != null ? r.getStorePurchaseCost() : BigDecimal.ZERO;
                        break;
                    case "store_completed_purchase_orders":
                        valueExtractor = r -> r.getStoreCompletedPurchaseOrders() != null ? r.getStoreCompletedPurchaseOrders() : 0;
                        break;
                    case "store_purchased_quantity":
                        valueExtractor = r -> r.getStorePurchasedQuantity() != null ? r.getStorePurchasedQuantity() : 0;
                        break;
                    case "store_total_acquired_quantity":
                        valueExtractor = r -> r.getStoreTotalAcquiredQuantity() != null ? r.getStoreTotalAcquiredQuantity() : 0;
                        break;
                    case "store_total_acquisition_cost":
                    default:
                        valueExtractor = r -> r.getStoreTotalAcquisitionCost() != null ? r.getStoreTotalAcquisitionCost() : BigDecimal.ZERO;
                        break;
                }

                // 為每個門店構建 Series
                List<Map<String, Object>> seriesList = new ArrayList<>();
                for (Long storeIdParam : storeIds) {
                    String storeName = storeNameMap.getOrDefault(storeIdParam, "門店 ID:" + storeIdParam);
                    Map<LocalDate, StoreDailyReport> dateMap = storeDataMap.get(storeIdParam);

                    List<BigDecimal> dataValues = dates.stream().map(d -> {
                        if (dateMap == null) return BigDecimal.ZERO;
                        StoreDailyReport r = dateMap.get(LocalDate.parse(d));
                        Number val = (r != null) ? valueExtractor.apply(r) : 0;
                        return val instanceof BigDecimal ? (BigDecimal) val : new BigDecimal(val.toString());
                    }).collect(Collectors.toList());

                    // 統一使用 buildSeries，標記為非整數類型以保持 ECharts 兼容性
                    seriesList.add(buildSeries(storeName, dates, dataValues, false));
                }

                Map<String, Object> response = new HashMap<>();
                response.put("success", true);
                response.put("dates", dates);
                response.put("series", seriesList);
                return ResponseEntity.ok(response);
            }

            // ==========================================
            // 【場景 C】原有其他模式保持不變
            // ==========================================
            List<Map<String, Object>> seriesList = new ArrayList<>();

            java.util.function.Function<LocalDate, BigDecimal> getOnlineCost = (d) -> {
                DailyBusinessReport r = reportMap.get(d);
                return (r != null && r.getOnlineAcquisitionCost() != null) ? r.getOnlineAcquisitionCost() : BigDecimal.ZERO;
            };
            java.util.function.Function<LocalDate, BigDecimal> getOfflineCost = (d) -> {
                DailyBusinessReport r = reportMap.get(d);
                return (r != null && r.getOfflineAcquisitionCost() != null) ? r.getOfflineAcquisitionCost() : BigDecimal.ZERO;
            };
            java.util.function.Function<LocalDate, BigDecimal> getTotalCost = (d) -> {
                DailyBusinessReport r = reportMap.get(d);
                return (r != null && r.getTotalAcquisitionCost() != null) ? r.getTotalAcquisitionCost() : BigDecimal.ZERO;
            };

            switch (mode) {
                case "ONLINE_ONLY":
                    seriesList.add(buildSeries("線上收購支出", dates,
                            dates.stream().map(d -> getOnlineCost.apply(LocalDate.parse(d))).collect(Collectors.toList())));
                    break;
                case "OFFLINE_ONLY":
                    seriesList.add(buildSeries("線下收購支出", dates,
                            dates.stream().map(d -> getOfflineCost.apply(LocalDate.parse(d))).collect(Collectors.toList())));
                    break;
                case "TOTAL_ONLY":
                    seriesList.add(buildSeries("全平臺總收購支出", dates,
                            dates.stream().map(d -> getTotalCost.apply(LocalDate.parse(d))).collect(Collectors.toList())));
                    break;
                case "ONLINE_VS_OFFLINE":
                    seriesList.add(buildSeries("線上收購支出", dates,
                            dates.stream().map(d -> getOnlineCost.apply(LocalDate.parse(d))).collect(Collectors.toList())));
                    seriesList.add(buildSeries("線下收購支出", dates,
                            dates.stream().map(d -> getOfflineCost.apply(LocalDate.parse(d))).collect(Collectors.toList())));
                    break;
                default:
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "未知的對比模式"));
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("dates", dates);
            response.put("series", seriesList);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }
    }

    // 重載 buildSeries 以支持標記整數型數據（用於右Y軸或不同樣式）
    private Map<String, Object> buildSeries(String name, List<String> dates, List<BigDecimal> data) {
        return buildSeries(name, dates, data, false);
    }

    private Map<String, Object> buildSeries(String name, List<String> dates, List<BigDecimal> data, boolean isIntegerType) {
        Map<String, Object> s = new HashMap<>();
        s.put("name", name);
        s.put("data", data);
        s.put("isIntegerType", isIntegerType); // 標記此系列為計數型數據
        return s;
    }

    /**
     * API: 獲取每日新增註冊用戶趨勢數據
     * 路徑：/admin/api/dashboard/new-users-trend
     */
    @GetMapping("/api/dashboard/new-users-trend")
    @ResponseBody
    public ResponseEntity<?> getNewUsersTrend(
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @RequestParam LocalDate startDate,
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            @RequestParam LocalDate endDate
    ) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "日期範圍無效"));
        }

        try {
            // 1. 生成連續日期序列 (X軸)
            List<String> dates = new ArrayList<>();
            LocalDate curr = startDate;
            while (!curr.isAfter(endDate)) {
                dates.add(curr.toString());
                curr = curr.plusDays(1);
            }

            // 2. 查詢數據庫獲取每日報表
            List<DailyBusinessReport> reports = dailyReportRepo.findByReportDateBetween(startDate, endDate);
            Map<LocalDate, DailyBusinessReport> reportMap = reports.stream()
                    .collect(Collectors.toMap(DailyBusinessReport::getReportDate, r -> r));

            // 3. 提取每日新增用戶數
            List<Integer> newUsersData = dates.stream().map(d -> {
                DailyBusinessReport r = reportMap.get(LocalDate.parse(d));
                return (r != null && r.getNewUsers() != null) ? r.getNewUsers() : 0;
            }).collect(Collectors.toList());

            // 4. 構建響應
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("dates", dates);
            response.put("newUsersData", newUsersData);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "查詢失敗: " + e.getMessage()));
        }
    }


    /**
     * 【真實API】獲取銷售分析可用的統計年份列表
     * 從 QuarterlySalesReport 表中提取不重複的年份，按降序排列
     */
    @GetMapping("/api/dashboard/sales-analysis/available-years")
    @ResponseBody
    public ResponseEntity<?> getAvailableAnalysisYears() {
        try {
            // 使用原生 SQL 或 JPQL 去重提取年份
            List<Integer> years = quarterlySalesReportRepository.findDistinctYears();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", years); // 例如: [2026, 2025, 2024]
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    /**
     * 【真實API】獲取銷售分析可用的品牌列表
     * 從 QuarterlySalesReport 表中提取不重複的品牌名稱，按字母排序
     */
    @GetMapping("/api/dashboard/sales-analysis/available-brands")
    @ResponseBody
    public ResponseEntity<?> getAvailableAnalysisBrands() {
        try {
            // 使用原生 SQL 或 JPQL 去重提取品牌，並過濾掉 null 或空字符串
            List<String> brands = quarterlySalesReportRepository.findDistinctBrands();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", brands);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @GetMapping("/api/dashboard/sales-analysis/products-by-category")
    @ResponseBody
    public ResponseEntity<?> getProductsByCategory(@RequestParam String category) {
        // 查詢 QuarterlySalesReport 表中 category 匹配且不重複的 productName
        List<String> productNames = quarterlySalesReportRepository
                .findDistinctProductNamesByCategory(category);

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", productNames.stream()
                .map(name -> Map.of("productName", name))
                .collect(Collectors.toList()));

        return ResponseEntity.ok(response);
    }

    /**
     * API: 獲取銷售分析面板中的產品名稱列表 (用於預覽區)
     * 從 QuarterlySalesReport 表中提取不重複的 productName
     */
    @GetMapping("/api/dashboard/sales-analysis/product-names")
    @ResponseBody
    public ResponseEntity<?> getProductNames() {
        try {
            // 調用 Repository 方法獲取去重後的 productName
            List<String> names = quarterlySalesReportRepository.findDistinctProductNames();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", names);

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(
                    Map.of("success", false, "message", "獲取產品名稱失敗: " + e.getMessage())
            );
        }
    }

    /**
     * 【新增API】獲取銷售分析可用的分類列表
     * 從 QuarterlySalesReport 表中提取不重複的分類 key，按字母排序
     */
    @GetMapping("/api/dashboard/sales-analysis/available-categories")
    @ResponseBody
    public ResponseEntity<?> getAvailableAnalysisCategories() {
        try {
            // 假設你的 Repository 中有 findDistinctCategories() 方法
            // 如果沒有，需要先在 QuarterlySalesReportRepository 中添加：

            List<String> categories = quarterlySalesReportRepository.findDistinctCategories();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", categories);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    /**
     * 獲取指定年份（及可選季度）下實際有銷售數據的渠道與門店ID列表
     */
    @GetMapping("/api/dashboard/sales-analysis/available-channels-stores")
    @ResponseBody
    public ResponseEntity<?> getAvailableChannelsAndStores(
            @RequestParam(required = false) List<Integer> years,
            @RequestParam(required = false) List<Integer> quarters) { // 【新增】接收季度參數

        if (years == null || years.isEmpty()) {
            return ResponseEntity.ok(Map.of("success", true, "channels", new ArrayList<>(), "storeIds", new ArrayList<>()));
        }

        try {
            List<Object[]> results;

            // 【核心邏輯】：根據是否傳遞了 quarters 決定調用哪個 Repository 方法
            if (quarters != null && !quarters.isEmpty()) {
                // 情況 A：按季度細分 -> 查詢特定年份+特定季度的數據
                results = quarterlySalesReportRepository.findDistinctChannelsAndStoreIdsByYearsAndQuarters(years, quarters);
            } else {
                // 情況 B：按年匯總 -> 查詢特定年份的所有數據
                results = quarterlySalesReportRepository.findDistinctChannelsAndStoreIdsByYears(years);
            }

            Set<String> channels = new HashSet<>();
            Set<Long> storeIds = new HashSet<>();

            for (Object[] row : results) {
                String channel = (String) row[0];
                Long sId = (Long) row[1];

                if (channel != null) channels.add(channel);
                if (sId != null) storeIds.add(sId);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("channels", channels);
            response.put("storeIds", storeIds);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace(); // 建議加上日誌
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }
    /**
     * 【新增】獲取指定年份下實際有銷售數據的季度列表
     */
    @GetMapping("/api/dashboard/sales-analysis/available-quarters")
    @ResponseBody
    public ResponseEntity<?> getAvailableQuartersByYears(
            @RequestParam(required = false) List<Integer> years) {

        if (years == null || years.isEmpty()) {
            return ResponseEntity.ok(Map.of("success", true, "data", Map.of()));
        }

        try {
            // 查詢去重後的 (year, quarter) 組合
            List<Object[]> results = quarterlySalesReportRepository.findDistinctYearQuartersByYears(years);

            // 構建 Map: year -> Set<quarter>
            Map<Integer, Set<Integer>> yearQuarterMap = new HashMap<>();
            for (Object[] row : results) {
                Integer y = (Integer) row[0];
                Integer q = (Integer) row[1];
                yearQuarterMap.computeIfAbsent(y, k -> new HashSet<>()).add(q);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", yearQuarterMap);
            // 示例返回: {"2025": [4], "2026": [1, 2, 3, 4]}
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }



    @GetMapping("/api/dashboard/sales-analysis/available-brands-categories")
    @ResponseBody
    public ResponseEntity<?> getAvailableBrandsAndCategories(
            @RequestParam(required = false) List<Integer> years,
            @RequestParam(required = false) List<Integer> quarters,
            @RequestParam(required = false) String storeMode,
            @RequestParam(required = false) List<Long> storeIds,
            @RequestParam(required = false, defaultValue = "false") boolean hasOnline) { // 【新增】接收 hasOnline 參數

        if (years == null || years.isEmpty()) {
            return ResponseEntity.ok(Map.of("success", true, "brands", new ArrayList<>(), "categories", new ArrayList<>()));
        }

        try {
            // 【修復】調用 Repository 方法，傳遞所有必要參數
            List<Object[]> results = quarterlySalesReportRepository.findDistinctBrandsAndCategoriesByFilters(
                    years,
                    quarters,
                    storeMode,
                    storeIds,
                    hasOnline // 【新增】傳遞 hasOnline 標記
            );

            Set<String> brands = new TreeSet<>();
            Set<String> categories = new TreeSet<>();

            for (Object[] row : results) {
                String brand = (String) row[0];
                String category = (String) row[1];
                if (brand != null && !brand.trim().isEmpty()) brands.add(brand);
                if (category != null && !category.trim().isEmpty()) categories.add(category);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("brands", brands);
            response.put("categories", categories);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }

    /**
     * 【新增】獲取指定條件下實際有銷售數據的產品名稱列表
     */
    @GetMapping("/api/dashboard/sales-analysis/available-product-names")
    @ResponseBody
    public ResponseEntity<?> getAvailableProductNames(
            @RequestParam(required = false) List<Integer> years,
            @RequestParam(required = false) List<Integer> quarters,
            @RequestParam(required = false) String storeMode,
            @RequestParam(required = false) List<Long> storeIds,
            @RequestParam(required = false, defaultValue = "false") boolean hasOnline) { // 【新增】接收 hasOnline 參數

        if (years == null || years.isEmpty()) {
            return ResponseEntity.ok(Map.of("success", true, "productNames", new ArrayList<>()));
        }

        try {
            // 【修復】調用 Repository 方法，傳遞所有必要參數
            List<String> results = quarterlySalesReportRepository.findDistinctProductNamesByFilters(
                    years,
                    quarters,
                    storeMode,
                    storeIds,
                    hasOnline // 【新增】傳遞 hasOnline 標記
            );

            // 過濾空值並排序
            Set<String> validNames = results.stream()
                    .filter(name -> name != null && !name.trim().isEmpty())
                    .collect(Collectors.toCollection(TreeSet::new));

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("productNames", validNames);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", e.getMessage()));
        }
    }


    @PostMapping("/api/dashboard/sales-analysis")
    public ResponseEntity<?> getSalesAnalysis(@RequestBody SalesAnalysisRequest request) {
        // 1. 基礎校驗
        if (request.getYears() == null || request.getYears().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "請至少選擇一個統計年份"));
        }

        String groupBy = request.getGroupBy();
        if (groupBy == null) groupBy = "year";

        // ==========================================
        // 2. 【核心邏輯】解析篩選條件
        // ==========================================

        // --- A. 處理季度參數 ---
        List<Integer> filterQuarterIds = request.getQuarters();
        boolean filterQuarters = (filterQuarterIds != null && !filterQuarterIds.isEmpty());
        if (!filterQuarters) {
            filterQuarterIds = Collections.singletonList(-1); // 佔位符，JPQL 通過 :filterQuarters=false 忽略
        }

        // --- B. 處理品牌與分類篩選 ---
        List<String> rawBrands = request.getBrands();
        List<String> rawCategories = request.getCategories();

        // 過濾掉 "__ALL__" 或空值，構建實際篩選列表
        List<String> filterBrandList = (rawBrands != null && !rawBrands.contains("__ALL__"))
                ? rawBrands.stream().filter(b -> b != null && !b.trim().isEmpty()).collect(Collectors.toList())
                : Collections.emptyList();

        List<String> filterCategoryList = (rawCategories != null && !rawCategories.contains("__ALL__"))
                ? rawCategories.stream().filter(c -> c != null && !c.trim().isEmpty()).collect(Collectors.toList())
                : Collections.emptyList();

        boolean filterBrands = !filterBrandList.isEmpty();
        boolean filterCategories = !filterCategoryList.isEmpty();

        // 【防呆】確保傳入 Repository 的 List 永遠非空，避免 Hibernate 6 綁定異常
        if (!filterBrands) filterBrandList = Collections.singletonList("__EMPTY__");
        if (!filterCategories) filterCategoryList = Collections.singletonList("__EMPTY__");
        // -------------------------

        // --- B2. 處理產品名稱篩選 (hide 模式專用，與品牌/分類互斥) ---
        List<String> rawProductNames = request.getProductNames();
        List<String> filterProductNameList = (rawProductNames != null && !rawProductNames.contains("__ALL__"))
                ? rawProductNames.stream().filter(n -> n != null && !n.trim().isEmpty()).collect(Collectors.toList())
                : Collections.emptyList();

        boolean filterProductNames = !filterProductNameList.isEmpty();

        // 【防呆】佔位符，避免 Hibernate 6 空列表綁定異常
        if (!filterProductNames) filterProductNameList = Collections.singletonList("__EMPTY__");

        // 【核心互斥規則】只要傳了 productNames，品牌與分類一律強制失效
        // （不依賴前端誠實，後端數據層兜底）
        if (filterProductNames) {
            filterBrands = false;
            filterCategories = false;
            filterBrandList = Collections.singletonList("__EMPTY__");
            filterCategoryList = Collections.singletonList("__EMPTY__");
        }
        // ---------------------------------------------------------

        // --- C. 處理門店/渠道模式 ---
        String filterChannel = null;// 用於過濾 ONLINE/OFFLINE 渠道
        List<Long> filterStoreIds = new ArrayList<>(); // 初始化為空列表，避免 null
        boolean filterStores = false;//控制是否啟用門店 ID 過濾
        boolean includeOnlineWarehouse = false;  // 是否包含 store_id IS NULL 的數據

        String storeMode = request.getStoreMode();
        List<String> rawStoreIds = request.getStoreIds();

        if ("all".equals(storeMode)) {
            filterChannel = null;
            filterStoreIds = Collections.singletonList(-1L);
            filterStores = false;
            includeOnlineWarehouse = true;
        } else if ("online".equals(storeMode)) {
            filterChannel = "ONLINE";
            filterStoreIds = Collections.singletonList(-1L);
            filterStores = false;
            includeOnlineWarehouse = true;
        } else if ("offline".equals(storeMode)) {
            filterChannel = "OFFLINE";
            filterStoreIds = Collections.singletonList(-1L);
            filterStores = false;
            includeOnlineWarehouse = false;
        } else if ("specific".equals(storeMode) && rawStoreIds != null && !rawStoreIds.isEmpty()) {
            boolean hasOnlineTag = rawStoreIds.contains("ONLINE");

            List<Long> validStoreIds = rawStoreIds.stream()
                    .filter(id -> id != null && !"ONLINE".equals(id) && !"all".equals(id))
                    .map(id -> {
                        try { return Long.valueOf(id); }
                        catch (NumberFormatException e) { return null; }
                    })
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            if (hasOnlineTag && validStoreIds.isEmpty()) {
                filterChannel = "ONLINE";
                filterStoreIds = Collections.singletonList(-1L);
                filterStores = false;
                includeOnlineWarehouse = true;
            } else if (hasOnlineTag && !validStoreIds.isEmpty()) {
                filterChannel = null;
                filterStoreIds = validStoreIds;
                filterStores = true;
                includeOnlineWarehouse = true;
            } else {
                if (validStoreIds.isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "請至少選擇一個有效門店"));
                }
                filterChannel = null;
                filterStoreIds = validStoreIds;
                filterStores = true;
                includeOnlineWarehouse = false;
            }
        }

        if (filterProductNames && !List.of("store", "brand", "year", "year-quarter", "category", "product").contains(groupBy)) {
            return ResponseEntity.badRequest().body(Map.of("success", false,
                    "message", "「僅查看產品列表」模式目前支持「按門店/品牌/年度/年度-季度/分類/商品」分組統計"));
        }

        // ==========================================
        // 3. 數據收集容器（【新增】退貨指標）
        // ==========================================
        List<String> labels = new ArrayList<>();
        List<BigDecimal> amounts = new ArrayList<>();
        List<Integer> quantities = new ArrayList<>();
        List<BigDecimal> refundAmounts = new ArrayList<>();
        List<Integer> refundQtys = new ArrayList<>();

        try {
            switch (groupBy) {
                case "year":
                    List<Object[]> yearResults = quarterlySalesReportRepository.findAggregatedByYearFiltered(
                            request.getYears(), filterChannel, filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );
                    for (Object[] row : yearResults) {
                        labels.add(row[0] + "年");
                        amounts.add(row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO);
                        quantities.add(row[2] != null ? ((Number) row[2]).intValue() : 0);
                        // 【新增】row.length 防禦：Repository 未升級前也不會報錯
                        refundAmounts.add(row.length > 3 && row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 4 && row[4] != null ? ((Number) row[4]).intValue() : 0);
                    }
                    break;

                case "year-quarter":
                    if (request.getQuarters() == null || request.getQuarters().isEmpty()) {
                        return ResponseEntity.badRequest().body(Map.of("success", false, "message", "按季度細分時，請至少選擇一個季度"));
                    }
                    List<Object[]> quarterResults = quarterlySalesReportRepository.findAggregatedByQuarterFiltered(
                            request.getYears(), request.getQuarters(), filterChannel, filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );
                    for (Object[] row : quarterResults) {
                        labels.add(row[0] + "年 Q" + row[1]);
                        amounts.add(row[2] != null ? (BigDecimal) row[2] : BigDecimal.ZERO);
                        quantities.add(row[3] != null ? ((Number) row[3]).intValue() : 0);
                        // 【注意】year-quarter 因為多了 quarter 欄位，索引偏移 +1
                        refundAmounts.add(row.length > 4 && row[4] != null ? (BigDecimal) row[4] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 5 && row[5] != null ? ((Number) row[5]).intValue() : 0);
                    }
                    break;

                case "store":
                    List<Object[]> storeResults = quarterlySalesReportRepository.findAggregatedByStoreFiltered(
                            request.getYears(), filterQuarterIds, filterQuarters, filterChannel,
                            filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );

                    // 【核心優化】批量查詢門店名稱，避免 N+1 問題
                    List<Long> realStoreIds = storeResults.stream()
                            .map(row -> row[0] != null ? ((Number) row[0]).longValue() : null)
                            .filter(Objects::nonNull).distinct().collect(Collectors.toList());

                    Map<Long, String> storeNameMap = new HashMap<>();
                    if (!realStoreIds.isEmpty()) {
                        List<OfflineStore> stores = offlineStoreRepository.findAllById(realStoreIds);
                        storeNameMap = stores.stream()
                                .collect(Collectors.toMap(OfflineStore::getStoreId, OfflineStore::getName));
                    }

                    for (Object[] row : storeResults) {
                        Long sId = row[0] != null ? ((Number) row[0]).longValue() : null;
                        BigDecimal amount = row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
                        Integer qty = row[2] != null ? ((Number) row[2]).intValue() : 0;

                        String label = (sId == null) ? "線上總倉"
                                : storeNameMap.getOrDefault(sId, "未知門店 (" + sId + ")");

                        labels.add(label);
                        amounts.add(amount);
                        quantities.add(qty);
                        refundAmounts.add(row.length > 3 && row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 4 && row[4] != null ? ((Number) row[4]).intValue() : 0);
                    }
                    break;

                // 按品牌分組
                case "brand":
                    List<Object[]> brandResults = quarterlySalesReportRepository.findAggregatedByBrandFiltered(
                            request.getYears(), filterQuarterIds, filterQuarters, filterChannel, filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );
                    for (Object[] row : brandResults) {
                        String brandName = row[0] != null ? (String) row[0] : "未分類品牌";
                        BigDecimal amount = row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
                        Integer qty = row[2] != null ? ((Number) row[2]).intValue() : 0;

                        labels.add(brandName);
                        amounts.add(amount);
                        quantities.add(qty);
                        refundAmounts.add(row.length > 3 && row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 4 && row[4] != null ? ((Number) row[4]).intValue() : 0);
                    }
                    break;

                // 按分類分組
                case "category":
                    List<Object[]> categoryResults = quarterlySalesReportRepository.findAggregatedByCategoryFiltered(
                            request.getYears(), filterQuarterIds, filterQuarters, filterChannel, filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );
                    for (Object[] row : categoryResults) {
                        String categoryName = row[0] != null ? (String) row[0] : "未分類";
                        BigDecimal amount = row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
                        Integer qty = row[2] != null ? ((Number) row[2]).intValue() : 0;

                        labels.add(categoryName);
                        amounts.add(amount);
                        quantities.add(qty);
                        refundAmounts.add(row.length > 3 && row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 4 && row[4] != null ? ((Number) row[4]).intValue() : 0);
                    }
                    break;

                // 按商品分組（雙模式：show=品牌+分類過濾 / hide=產品名稱過濾）
                case "product":
                    List<Object[]> productResults = quarterlySalesReportRepository.findAggregatedByProductFiltered(
                            request.getYears(), filterQuarterIds, filterQuarters, filterChannel, filterStoreIds, filterStores, includeOnlineWarehouse,
                            filterBrandList, filterBrands, filterCategoryList, filterCategories,
                            filterProductNameList, filterProductNames
                    );
                    for (Object[] row : productResults) {
                        String productName = row[0] != null ? (String) row[0] : "未命名商品";
                        BigDecimal amount = row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO;
                        Integer qty = row[2] != null ? ((Number) row[2]).intValue() : 0;

                        labels.add(productName);
                        amounts.add(amount);
                        quantities.add(qty);
                        refundAmounts.add(row.length > 3 && row[3] != null ? (BigDecimal) row[3] : BigDecimal.ZERO);
                        refundQtys.add(row.length > 4 && row[4] != null ? ((Number) row[4]).intValue() : 0);
                    }
                    break;

                default:
                    return ResponseEntity.badRequest().body(Map.of("success", false, "message", "暫不支持的分組維度: " + groupBy));
            }

            // ==========================================
            // 4. 處理排序（【升級】支援四種排序依據）
            // ==========================================
            String metric = request.getMetric();
            String effectiveSortBasis = "amount";
            if ("both".equals(metric) || "all".equals(metric)) {
                String sb = request.getSortBasis();
                if ("all".equals(metric) && List.of("refundAmount", "refundQuantity").contains(sb)) {
                    effectiveSortBasis = sb;   // 退貨排序僅在 all 模式合法
                } else if ("quantity".equals(sb)) {
                    effectiveSortBasis = "quantity";
                }
            } else if ("quantity".equals(metric)) {
                effectiveSortBasis = "quantity";
            }

            Integer[] idx = new Integer[labels.size()];
            for (int i = 0; i < idx.length; i++) idx[i] = i;

            Comparator<Integer> cmp;
            switch (effectiveSortBasis) {
                case "quantity":       cmp = Comparator.comparingInt(quantities::get); break;
                case "refundAmount":   cmp = Comparator.comparing(refundAmounts::get); break;
                case "refundQuantity": cmp = Comparator.comparingInt(refundQtys::get); break;
                default:               cmp = Comparator.comparing(amounts::get);
            }
            Arrays.sort(idx, "asc".equals(request.getSortOrder()) ? cmp : cmp.reversed());

            List<String> sortedLabels = new ArrayList<>();
            List<BigDecimal> sortedAmounts = new ArrayList<>();
            List<Integer> sortedQuantities = new ArrayList<>();
            List<BigDecimal> sortedRefundAmounts = new ArrayList<>();
            List<Integer> sortedRefundQtys = new ArrayList<>();
            for (int i : idx) {
                sortedLabels.add(labels.get(i));
                sortedAmounts.add(amounts.get(i));
                sortedQuantities.add(quantities.get(i));
                sortedRefundAmounts.add(refundAmounts.get(i));
                sortedRefundQtys.add(refundQtys.get(i));
            }
            labels = sortedLabels;
            amounts = sortedAmounts;
            quantities = sortedQuantities;
            refundAmounts = sortedRefundAmounts;
            refundQtys = sortedRefundQtys;

            // ==========================================
            // 5. 構建響應（【升級】支援 1 / 2 / 4 條 series）
            // ==========================================
            List<Map<String, Object>> series = new ArrayList<>();
            if ("all".equals(request.getMetric())) {
                // 四條 series：金柱、紅柱、青線、紫虛線
                series.add(Map.of("name", "銷售金額 (HK$)", "data", amounts));
                series.add(Map.of("name", "退貨金額 (HK$)", "data", refundAmounts));
                series.add(Map.of("name", "銷售數量 (件)", "data", quantities));
                series.add(Map.of("name", "退貨數量 (件)", "data", refundQtys));
            } else if ("both".equals(request.getMetric())) {
                series.add(Map.of("name", "銷售金額 (HK$)", "data", amounts));
                series.add(Map.of("name", "銷售數量 (件)", "data", quantities));
            } else {
                boolean isQty = "quantity".equals(request.getMetric());
                series.add(Map.of("name", isQty ? "銷售數量 (件)" : "銷售金額 (HK$)",
                        "data", isQty ? quantities : amounts));
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("dates", labels);
            response.put("series", series);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "系統錯誤: " + e.getMessage()));
        }
    }
}