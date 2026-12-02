package org.example.website.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "daily_business_report", indexes = {
        @Index(name = "idx_daily_date", columnList = "report_date", unique = true)
})
@Data
public class DailyBusinessReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private Long reportId;

    /** 統計日期 (每天只能有一條記錄) */
    @Column(name = "report_date", nullable = false, unique = true)
    private LocalDate reportDate;

    // ================= 線上銷售與售後指標 =================
    @Column(name = "online_gmv", precision = 15, scale = 2)
    private BigDecimal onlineGmv = BigDecimal.ZERO;

    @Column(name = "online_orders")
    private Integer onlineOrders = 0;

    /** 線上售出件數 */
    @Column(name = "online_items_sold")
    private Integer onlineItemsSold = 0;

    /** 【兼容總覽】線上退款總額 (包含純退款與換貨抵扣，用於兼容舊邏輯或作為總覽) */
    @Column(name = "online_refund_amount", precision = 15, scale = 2)
    private BigDecimal onlineRefundAmount = BigDecimal.ZERO;

    /** 【對齊門店】線上純退款總額 (專門用於計算資金流失風險) */
    @Column(name = "online_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal onlinePureRefundAmount = BigDecimal.ZERO;

    /** 【對齊門店】線上換貨抵扣總額 (屬於銷售折讓，不計入純退款流失) */
    @Column(name = "online_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal onlineExchangeDeductionAmount = BigDecimal.ZERO;

    /** 線上退貨/換貨總件數 */
    @Column(name = "online_refund_count")
    private Integer onlineRefundCount = 0;

    /** 線上收購二手手錶總成本 */
    @Column(name = "online_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal onlineAcquisitionCost = BigDecimal.ZERO;

    // ================= 線下銷售與售後指標 (所有門店匯總) =================
    @Column(name = "offline_gmv", precision = 15, scale = 2)
    private BigDecimal offlineGmv = BigDecimal.ZERO;

    @Column(name = "offline_orders")
    private Integer offlineOrders = 0;

    /** 線下售出件數 */
    @Column(name = "offline_items_sold")
    private Integer offlineItemsSold = 0;

    /** 【兼容總覽】線下退款總額 (對應所有門店 storeRefundAmount 的匯總，用於兼容舊邏輯或作為總覽) */
    @Column(name = "offline_refund_amount", precision = 15, scale = 2)
    private BigDecimal offlineRefundAmount = BigDecimal.ZERO;

    /** 【對齊門店】線下純退款總額 (對應所有 store_pure_refund_amount 的匯總) */
    @Column(name = "offline_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal offlinePureRefundAmount = BigDecimal.ZERO;

    /** 【對齊門店】線下換貨抵扣總額 (對應所有 store_exchange_deduction_amount 的匯總) */
    @Column(name = "offline_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal offlineExchangeDeductionAmount = BigDecimal.ZERO;

    /** 線下退貨/換貨總件數 (對應所有 store_refund_count 的匯總) */
    @Column(name = "offline_refund_count")
    private Integer offlineRefundCount = 0;

    /** 線下收購二手手錶總成本 (對應所有 store_acquisition_cost 的匯總) */
    @Column(name = "offline_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal offlineAcquisitionCost = BigDecimal.ZERO;

    // ================= 全平台匯總指標 (線上 + 線下) =================
    @Column(name = "total_orders")
    private Integer totalOrders = 0;

    @Column(name = "total_items_sold")
    private Integer totalItemsSold = 0;

    /** 全平台退款總額 (線上退款總額 + 線下退款總額) */
    @Column(name = "total_refund_amount", precision = 15, scale = 2)
    private BigDecimal totalRefundAmount = BigDecimal.ZERO;

    /** 全平台總純退款金額 (線上純退款 + 線下純退款) */
    @Column(name = "total_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal totalPureRefundAmount = BigDecimal.ZERO;

    /** 全平台總換貨抵扣金額 (線上換貨抵扣 + 線下換貨抵扣) */
    @Column(name = "total_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal totalExchangeDeductionAmount = BigDecimal.ZERO;

    @Column(name = "total_refund_count")
    private Integer totalRefundCount = 0;

    /** 全平台收購二手手錶總成本 (線上收購 + 線下收購) */
    @Column(name = "total_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal totalAcquisitionCost = BigDecimal.ZERO;

    /** 全平台總 GMV (線上 + 線下) */
    @Column(name = "total_gmv", precision = 15, scale = 2)
    private BigDecimal totalGmv = BigDecimal.ZERO;

    // ================= 平台活躍度指標 =================
    /** 當日新註冊用戶數 */
    @Column(name = "new_users")
    private Integer newUsers = 0;

    /** 當日新增出售申請數 */
    @Column(name = "new_sell_applications")
    private Integer newSellApplications = 0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}