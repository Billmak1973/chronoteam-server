package org.example.website.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "store_daily_report", indexes = {
        @Index(name = "uk_store_date", columnList = "store_id, report_date", unique = true)
})
@Data
public class StoreDailyReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private Long reportId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private OfflineStore store;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    // ================= 門店銷售指標 =================
    @Column(name = "store_gmv", precision = 15, scale = 2)
    private BigDecimal storeGmv = BigDecimal.ZERO;

    @Column(name = "store_orders")
    private Integer storeOrders = 0;

    // 門店當日售出件數
    @Column(name = "store_items_sold")
    private Integer storeItemsSold = 0;

    // ================= 門店退貨/換貨指標 =================
    @Column(name = "store_refund_amount", precision = 15, scale = 2)
    private BigDecimal storeRefundAmount = BigDecimal.ZERO;

    @Column(name = "store_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal storePureRefundAmount = BigDecimal.ZERO;

    @Column(name = "store_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal storeExchangeDeductionAmount = BigDecimal.ZERO;

    @Column(name = "store_refund_count")
    private Integer storeRefundCount = 0;

    // ================= 門店收購指標 (C2B: 散客出售申請) =================

    /**
     * 【C2B】門店當日散客出售成交總金額
     * 用途：專門統計從散客手中收購手錶所支付的現金總額。
     * 對應實體：SellApplication.finalPrice (狀態變更為 COMPLETED 時累加)
     */
    @Column(name = "store_c2b_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal storeC2bAcquisitionCost = BigDecimal.ZERO;

    /**
     * 【C2B】門店當日成功採納的散客出售申請單數
     * 用途：衡量前線店員與散客談判並成功收貨的「筆數」。
     */
    @Column(name = "store_accepted_sell_applications")
    private Integer storeAcceptedSellApplications = 0;

    /**
     * 【C2B】門店當日通過散客出售入庫的手錶總件數
     * 用途：精確衡量 C2B 渠道帶來的物理庫存增量。
     */
    @Column(name = "store_c2b_acquired_quantity")
    private Integer storeC2bAcquiredQuantity = 0;

    /**
     * 門店當日新增散客出售申請數 (無論是否成交)
     * 用途：衡量門店的潛在客源流量。
     */
    @Column(name = "store_new_sell_applications")
    private Integer storeNewSellApplications = 0;


    // ================= 門店採購指標 (B2B: 供應商進貨) =================

    /**
     * 【B2B】門店當日採購進貨總成本
     * 用途：財務審計，統計從供應商處花費的金額。
     * 對應實體：PurchaseOrder.totalCost (狀態變更為 COMPLETED 時累加)
     */
    @Column(name = "store_purchase_cost", precision = 15, scale = 2)
    private BigDecimal storePurchaseCost = BigDecimal.ZERO;

    /**
     * 【B2B】門店當日成功完成的採購訂單筆數
     * 用途：衡量採購人員的工作量（完成了多少筆進貨單）。
     */
    @Column(name = "store_completed_purchase_orders")
    private Integer storeCompletedPurchaseOrders = 0;

    /**
     * 【B2B】門店當日通過採購訂單進貨的手錶件數
     * 用途：衡量通過供應鏈渠道獲取的庫存數量。
     */
    @Column(name = "store_purchased_quantity")
    private Integer storePurchasedQuantity = 0;

    // ================= 綜合匯總指標 (方便前端直接讀取總成本) =================

    /**
     * 【綜合】門店當日總收購成本 (C2B + B2B)
     * 用途：計算當日毛利潤時的總支出項。
     * 計算邏輯：store_c2b_acquisition_cost + store_purchase_cost
     * 注意：此字段可由後端自動維護，或在前端展示時動態相加，保持數據一致性。
     */
    @Column(name = "store_total_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal storeTotalAcquisitionCost = BigDecimal.ZERO;

    /**
     * 【綜合】門店當日總入庫件數 (C2B + B2B)
     * 用途：衡量庫存實際物理增加的總量。
     */
    @Column(name = "store_total_acquired_quantity")
    private Integer storeTotalAcquiredQuantity = 0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}