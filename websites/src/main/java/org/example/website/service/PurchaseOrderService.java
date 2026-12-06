package org.example.website.service;

import lombok.RequiredArgsConstructor;
import org.example.website.controller.AdminPurchaseController;
import org.example.website.entity.*;
import org.example.website.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ProductRepository productRepository;
    private final OfflineStoreRepository offlineStoreRepository;
    private final DailyBusinessReportRepository dailyBusinessReportRepository;
    private final  InventoryManagementService inventoryManagementService;
    private final StoreDailyReportRepository storeDailyReportRepository;

    @Transactional
    public PurchaseOrder createPurchaseOrder(AdminPurchaseController.PurchaseOrderRequest request,
                                             User operator) {
        // 1. 验证商品是否存在
        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new RuntimeException("商品不存在，ID: " + request.getProductId()));

        // 2. 创建采购订单实体
        PurchaseOrder order = new PurchaseOrder();
        order.setProduct(product);
        order.setQuantity(request.getQuantity());
        order.setTotalCost(request.getTotalCost());
        order.setSupplier(request.getSupplier());
        order.setRemark(request.getRemark());
        order.setOperator(operator);

        // 3. 设置仓库类型
        try {
            order.setWarehouseType(PurchaseOrder.WarehouseType.valueOf(request.getWarehouseType()));
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("无效的仓库类型: " + request.getWarehouseType());
        }

        // 4. 如果是线下仓库，验证门店
        if (order.getWarehouseType() == PurchaseOrder.WarehouseType.OFFLINE) {
            if (request.getStoreId() == null) {
                throw new RuntimeException("线下仓库必须指定门店ID");
            }
            OfflineStore store = offlineStoreRepository.findById(request.getStoreId())
                    .orElseThrow(() -> new RuntimeException("门店不存在，ID: " + request.getStoreId()));
            order.setStore(store);
        }

        // 5. 设置进货日期（默认为今天）
        order.setPurchaseDate(request.getPurchaseDate() != null
                ? request.getPurchaseDate()
                : LocalDate.now());

        // 6. 设置状态为待入库
        order.setStatus(PurchaseOrder.PurchaseStatus.PENDING);

        // 7. 保存到数据库
        return purchaseOrderRepository.save(order);
    }

    // 編輯採購訂單的方法
    @Transactional
    public PurchaseOrder updatePurchaseOrder(Long purchaseId, AdminPurchaseController.PurchaseOrderRequest request, User operator) {
        // 1. 查找現有訂單
        PurchaseOrder order = purchaseOrderRepository.findById(purchaseId)
                .orElseThrow(() -> new RuntimeException("採購訂單不存在，ID: " + purchaseId));

        // 【新增 2】：核心保護！如果訂單已經是 COMPLETED，禁止修改，防止財務數據重複計算或被篡改
        if (order.getStatus() == PurchaseOrder.PurchaseStatus.COMPLETED) {
            throw new RuntimeException("已完成入庫的採購訂單不可修改。如需調整，請聯繫系統管理員或創建庫存調整日誌。");
        }

        // 記錄修改前的狀態，用於判斷是否剛剛變更為 COMPLETED
        PurchaseOrder.PurchaseStatus oldStatus = order.getStatus();

        // 2. 如果商品ID改變了，驗證新商品是否存在並更新
        if (!order.getProduct().getProductId().equals(request.getProductId())) {
            Product product = productRepository.findById(request.getProductId())
                    .orElseThrow(() -> new RuntimeException("商品不存在，ID: " + request.getProductId()));
            order.setProduct(product);
        }

        // 3. 更新基本字段
        order.setQuantity(request.getQuantity());
        order.setTotalCost(request.getTotalCost());
        order.setSupplier(request.getSupplier());
        order.setRemark(request.getRemark());
        order.setPurchaseDate(request.getPurchaseDate() != null ? request.getPurchaseDate() : LocalDate.now());

        // 4. 設置倉庫類型
        try {
            order.setWarehouseType(PurchaseOrder.WarehouseType.valueOf(request.getWarehouseType()));
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("無效的倉庫類型: " + request.getWarehouseType());
        }

        // 5. 如果是線下倉庫，驗證門店；如果是線上，清空門店關聯
        if (order.getWarehouseType() == PurchaseOrder.WarehouseType.OFFLINE) {
            if (request.getStoreId() == null) {
                throw new RuntimeException("線下倉庫必須指定門店ID");
            }
            OfflineStore store = offlineStoreRepository.findById(request.getStoreId())
                    .orElseThrow(() -> new RuntimeException("門店不存在，ID: " + request.getStoreId()));
            order.setStore(store);
        } else {
            order.setStore(null); // 切換回線上總倉時，清空門店關聯
        }

        // 6. 更新狀態
        PurchaseOrder.PurchaseStatus newStatus = order.getStatus(); // 默認保持原狀態
        if (request.getStatus() != null && !request.getStatus().isEmpty()) {
            try {
                newStatus = PurchaseOrder.PurchaseStatus.valueOf(request.getStatus());
                order.setStatus(newStatus);
            } catch (IllegalArgumentException e) {
                throw new RuntimeException("無效的訂單狀態: " + request.getStatus());
            }
        }

        // 【核心修改 3】：如果狀態從 PENDING 變更為 COMPLETED，則將成本精確計入當日的 DailyBusinessReport
        if (newStatus == PurchaseOrder.PurchaseStatus.COMPLETED && oldStatus != PurchaseOrder.PurchaseStatus.COMPLETED) {
            LocalDate reportDate = LocalDate.now();

            // ==========================================
            // A. 更新【全平台】每日業務報表 (保持原有邏輯不變)
            // ==========================================
            DailyBusinessReport report = dailyBusinessReportRepository.findByReportDate(reportDate)
                    .orElseGet(() -> {
                        DailyBusinessReport newReport = new DailyBusinessReport();
                        newReport.setReportDate(reportDate);
                        return newReport;
                    });

            BigDecimal orderCost = order.getTotalCost() != null ? order.getTotalCost() : BigDecimal.ZERO;

            BigDecimal currentOnlineCost = report.getOnlineAcquisitionCost() != null ? report.getOnlineAcquisitionCost() : BigDecimal.ZERO;
            BigDecimal currentOfflineCost = report.getOfflineAcquisitionCost() != null ? report.getOfflineAcquisitionCost() : BigDecimal.ZERO;
            BigDecimal currentTotalCost = report.getTotalAcquisitionCost() != null ? report.getTotalAcquisitionCost() : BigDecimal.ZERO;

            if (order.getWarehouseType() == PurchaseOrder.WarehouseType.ONLINE) {
                report.setOnlineAcquisitionCost(currentOnlineCost.add(orderCost));
            } else if (order.getWarehouseType() == PurchaseOrder.WarehouseType.OFFLINE) {
                report.setOfflineAcquisitionCost(currentOfflineCost.add(orderCost));
            }
            report.setTotalAcquisitionCost(currentTotalCost.add(orderCost));
            dailyBusinessReportRepository.save(report);

            // ==========================================
            // B. 【核心修復】若是線下門店採購，同步更新【門店日報表】的多維度指標
            //    適配拆分後的 StoreDailyReport 實體結構
            // ==========================================
            if (order.getWarehouseType() == PurchaseOrder.WarehouseType.OFFLINE && order.getStore() != null) {
                Long storeId = order.getStore().getStoreId();
                Integer orderQty = order.getQuantity() != null ? order.getQuantity() : 0;

                StoreDailyReport storeReport = storeDailyReportRepository
                        .findByStore_StoreIdAndReportDate(storeId, reportDate)
                        .orElseGet(() -> {
                            StoreDailyReport newStoreReport = new StoreDailyReport();
                            newStoreReport.setStore(order.getStore());
                            newStoreReport.setReportDate(reportDate);
                            // 初始化所有必要字段防止 NullPointer
                            newStoreReport.setStoreGmv(BigDecimal.ZERO);
                            newStoreReport.setStoreOrders(0);
                            newStoreReport.setStoreRefundAmount(BigDecimal.ZERO);
                            newStoreReport.setStoreRefundCount(0);

                            // ★ 初始化拆分後的 C2B/B2B 專項字段
                            newStoreReport.setStoreC2bAcquisitionCost(BigDecimal.ZERO);
                            newStoreReport.setStoreAcceptedSellApplications(0);
                            newStoreReport.setStoreC2bAcquiredQuantity(0);
                            newStoreReport.setStoreNewSellApplications(0);

                            // ★ 初始化 B2B 專項字段
                            newStoreReport.setStorePurchaseCost(BigDecimal.ZERO);
                            newStoreReport.setStoreCompletedPurchaseOrders(0);
                            newStoreReport.setStorePurchasedQuantity(0);

                            // ★ 初始化綜合匯總字段
                            newStoreReport.setStoreTotalAcquisitionCost(BigDecimal.ZERO);
                            newStoreReport.setStoreTotalAcquiredQuantity(0);

                            return newStoreReport;
                        });

                // 1. 累加 B2B 採購專項成本
                BigDecimal currentB2bCost = storeReport.getStorePurchaseCost() != null
                        ? storeReport.getStorePurchaseCost() : BigDecimal.ZERO;
                storeReport.setStorePurchaseCost(currentB2bCost.add(orderCost));

                // 2. 累加 B2B 採購單數 (筆數)
                Integer currentCompletedPOs = storeReport.getStoreCompletedPurchaseOrders() != null
                        ? storeReport.getStoreCompletedPurchaseOrders() : 0;
                storeReport.setStoreCompletedPurchaseOrders(currentCompletedPOs + 1);

                // 3. 累加 B2B 採購件數 (物理數量)
                Integer currentB2bQty = storeReport.getStorePurchasedQuantity() != null
                        ? storeReport.getStorePurchasedQuantity() : 0;
                storeReport.setStorePurchasedQuantity(currentB2bQty + orderQty);

                // ★ 4. 【關鍵】同步刷新【綜合】總收購成本 (C2B + B2B)
                BigDecimal currentC2bCost = storeReport.getStoreC2bAcquisitionCost() != null
                        ? storeReport.getStoreC2bAcquisitionCost() : BigDecimal.ZERO;
                storeReport.setStoreTotalAcquisitionCost(currentC2bCost.add(storeReport.getStorePurchaseCost()));

                // ★ 5. 【關鍵】同步刷新【綜合】總入庫件數 (C2B + B2B)
                Integer currentC2bQty = storeReport.getStoreC2bAcquiredQuantity() != null
                        ? storeReport.getStoreC2bAcquiredQuantity() : 0;
                storeReport.setStoreTotalAcquiredQuantity(currentC2bQty + storeReport.getStorePurchasedQuantity());

                storeDailyReportRepository.save(storeReport);
            }
        }

        // 7. 保存到數據庫
        return purchaseOrderRepository.save(order);
    }

    /**
     * 處理採購訂單入庫
     */
    @Transactional
    public void processStockIn(Long purchaseId, String operatorUsername) {
        // 1. 查找訂單
        PurchaseOrder order = purchaseOrderRepository.findById(purchaseId)
                .orElseThrow(() -> new RuntimeException("採購訂單不存在，ID: " + purchaseId));

        // 2. 核心校驗：只有 COMPLETED 狀態才能入庫
        if (order.getStatus() != PurchaseOrder.PurchaseStatus.COMPLETED) {
            throw new RuntimeException("只有狀態為「已完成」的訂單才能執行入庫操作！");
        }

        // 3. 防呆校驗：防止重複入庫
        if (Boolean.TRUE.equals(order.getIsStockedIn())) {
            throw new RuntimeException("該訂單已經入庫，請勿重複操作！");
        }

        // 4. 【核心修改】：調用採購入庫方法，並接收返回的 logId
        Long logId = inventoryManagementService.purchaseInStock(order, operatorUsername);

        // 5. 將生成的日誌 ID 關聯到採購訂單
        order.setInventoryRecordId(logId);

        // 6. 標記訂單為已入庫
        order.setIsStockedIn(true);
        purchaseOrderRepository.save(order);
    }
}