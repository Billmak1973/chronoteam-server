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
     * 門店當日收購總成本 (包含：散客出售 + B端進貨)
     * 注意：這裡保持合併，因為財務上都是現金流出用於獲取庫存。
     * 如果需要細分，可以拆分為 store_c2b_acquisition_cost 和 store_b2b_purchase_cost
     */
    @Column(name = "store_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal storeAcquisitionCost = BigDecimal.ZERO;

    /**
     * 【C2B】門店當日成功採納的散客出售申請單數
     * 用途：衡量前線店員與散客談判並成功收貨的「筆數」。
     */
    @Column(name = "store_accepted_sell_applications")
    private Integer storeAcceptedSellApplications = 0;

    /**
     * 【C2B + B2B】門店當日成功收購/進貨的手錶總件數
     * 用途：衡量庫存實際物理增加的總量。
     * 計算邏輯：SellApplication 入庫件數 + PurchaseOrder 入庫件數
     */
    @Column(name = "store_acquired_quantity")
    private Integer storeAcquiredQuantity = 0;

    /**
     * 門店當日新增散客出售申請數 (無論是否成交)
     * 用途：衡量門店的潛在客源流量。
     */
    @Column(name = "store_new_sell_applications")
    private Integer storeNewSellApplications = 0;


    // ================= 門店採購指標 (B2B: 供應商進貨) =================

    /**
     * 【B2B】門店當日成功完成的採購訂單筆數
     * 用途：衡量採購人員的工作量（完成了多少筆進貨單）。
     * 對應實體：PurchaseOrder (狀態變更為 COMPLETED 且入庫目標為該門店)
     */
    @Column(name = "store_completed_purchase_orders")
    private Integer storeCompletedPurchaseOrders = 0;

    /**
     * 【B2B】門店當日通過採購訂單進貨的手錶件數
     * 用途：衡量通過供應鏈渠道獲取的庫存數量。
     * 對應實體：PurchaseOrder.quantity
     */
    @Column(name = "store_purchased_quantity")
    private Integer storePurchasedQuantity = 0;

    /**
     * 【B2B】門店當日採購進貨總成本
     * 用途：財務審計，統計從供應商處花費的金額。
     * 注意：如果 store_acquisition_cost 是合併字段，此字段可用於內部對賬或拆分報表。
     * 如果希望財務報表簡潔，可以不加此字段，僅用 store_acquisition_cost 涵蓋所有支出。
     * 這裡建議加上，以便區分 C2B 和 B2B 的成本構成。
     */
    @Column(name = "store_purchase_cost", precision = 15, scale = 2)
    private BigDecimal storePurchaseCost = BigDecimal.ZERO;


    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}