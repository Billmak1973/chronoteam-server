package org.example.website.controller;

import org.example.website.entity.*;
import org.example.website.repository.*;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin")
public class AdminDashboardController {

    private final SellApplicationRepository sellApplicationRepository;
    private final DailyBusinessReportRepository dailyReportRepo;
    private final StoreDailyReportRepository storeReportRepo;
    private final OrderRepository orderRepo;
    private final OfflineStoreRepository offlineStoreRepository;

    public AdminDashboardController(SellApplicationRepository sellApplicationRepository,
                                    DailyBusinessReportRepository dailyReportRepo,
                                    StoreDailyReportRepository storeReportRepo,
                                    OrderRepository orderRepo,
                                    OfflineStoreRepository offlineStoreRepository) {
        this.sellApplicationRepository = sellApplicationRepository;
        this.dailyReportRepo = dailyReportRepo;
        this.storeReportRepo = storeReportRepo;
        this.orderRepo = orderRepo;
        this.offlineStoreRepository = offlineStoreRepository;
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

            if (count <= 0) continue;

            Map<String, Object> map = new HashMap<>();
            map.put("storeId", store.getStoreId());
            map.put("storeName", store.getName());
            map.put("isActive", store.getIsActive());
            map.put("count", count);

            pendingAppsByStore.add(map);
        }
        pendingAppsByStore.sort((a, b) -> Long.compare((long)b.get("count"), (long)a.get("count")));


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
                int orders    = (report.getStoreOrders()    != null) ? report.getStoreOrders()    : 0;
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

        // ================= 7.5 今日收購成本渠道明細 (下面是有錯誤的） =================
        List<Map<String, Object>> acquisitionCostDetailsByChannel = new ArrayList<>();
        BigDecimal totalAcqCostForModal = BigDecimal.ZERO;

        // A. 線上總倉收購成本 (通常線上只有 B2B 或統一歸類，這裡假設全部歸為 B2B/採購)
        if (onlineAcqCost.compareTo(BigDecimal.ZERO) > 0) {
            Map<String, Object> onlineMap = new HashMap<>();
            onlineMap.put("channelName", "線上總倉");
            onlineMap.put("acquisitionCost", onlineAcqCost);
            // 【關鍵】線上無散客出售，故 c2bCost 為 0；b2bCost 等於總收購
            onlineMap.put("c2bCost", BigDecimal.ZERO);
            onlineMap.put("b2bCost", onlineAcqCost);
            onlineMap.put("orderCount", 0);
            acquisitionCostDetailsByChannel.add(onlineMap);
            totalAcqCostForModal = totalAcqCostForModal.add(onlineAcqCost);
        }

        // B. 線下門店收購成本 (★ 核心修改：精確拆分 C2B 與 B2B)
        if (storeReports != null) {
            for (StoreDailyReport report : storeReports) {
                BigDecimal storeTotalAcqCost = report.getStoreTotalAcquisitionCost() != null
                        ? report.getStoreTotalAcquisitionCost()
                        : BigDecimal.ZERO;

                // 【精準取值】對應實體類的 store_c2b_acquisition_cost 和 store_purchase_cost
                BigDecimal c2bCost = report.getStoreC2bAcquisitionCost() != null
                        ? report.getStoreC2bAcquisitionCost()
                        : BigDecimal.ZERO;
                BigDecimal b2bCost = report.getStorePurchaseCost() != null
                        ? report.getStorePurchaseCost()
                        : BigDecimal.ZERO;

                // 只要總成本大於 0 就顯示該門店
                if (storeTotalAcqCost.compareTo(BigDecimal.ZERO) > 0) {
                    Map<String, Object> map = new HashMap<>();
                    map.put("channelName", report.getStore() != null ? report.getStore().getName() : "未知門店");
                    map.put("acquisitionCost", storeTotalAcqCost);

                    // 【關鍵】必須顯式放入這兩個 Key，防止前端 th:if 判斷時報錯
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
        model.addAttribute("totalPureRefundForModal",totalPureRefundForModal);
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
                    LocalDate date = (LocalDate) row[1];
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
}
