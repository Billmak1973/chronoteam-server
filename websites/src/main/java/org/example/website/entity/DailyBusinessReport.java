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

    // ================= 1. 線上銷售與售後指標 (Online) =================
    @Column(name = "online_gmv", precision = 15, scale = 2)
    private BigDecimal onlineGmv = BigDecimal.ZERO;

    @Column(name = "online_orders")
    private Integer onlineOrders = 0;

    @Column(name = "online_items_sold")
    private Integer onlineItemsSold = 0;

    // 線上退款細分 (與門店對齊，方便財務對賬)
    @Column(name = "online_refund_amount", precision = 15, scale = 2)
    private BigDecimal onlineRefundAmount = BigDecimal.ZERO; // 總退款

    @Column(name = "online_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal onlinePureRefundAmount = BigDecimal.ZERO; // 純資金流失

    @Column(name = "online_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal onlineExchangeDeductionAmount = BigDecimal.ZERO; // 換貨抵扣

    @Column(name = "online_refund_count")
    private Integer onlineRefundCount = 0;

    // 線上收購 (通常線上不涉及收購，除非有線上回收業務，否則默認為0)
    @Column(name = "online_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal onlineAcquisitionCost = BigDecimal.ZERO;


    // ================= 2. 線下銷售與售後指標 (Offline - All Stores Sum) =================
    // 注意：這裡是所有門店的【匯總】，不是單一門店
    @Column(name = "offline_gmv", precision = 15, scale = 2)
    private BigDecimal offlineGmv = BigDecimal.ZERO;

    @Column(name = "offline_orders")
    private Integer offlineOrders = 0;

    @Column(name = "offline_items_sold")
    private Integer offlineItemsSold = 0;

    // 線下退款細分 (由 StoreDailyReport 匯總而來)
    @Column(name = "offline_refund_amount", precision = 15, scale = 2)
    private BigDecimal offlineRefundAmount = BigDecimal.ZERO;

    @Column(name = "offline_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal offlinePureRefundAmount = BigDecimal.ZERO;

    @Column(name = "offline_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal offlineExchangeDeductionAmount = BigDecimal.ZERO;

    @Column(name = "offline_refund_count")
    private Integer offlineRefundCount = 0;

    // 線下收購總成本 (由 StoreDailyReport.store_acquisition_cost 匯總而來)
    // 這裡不區分 C2B/B2B，只關心今天門店一共花出去多少錢收貨
    @Column(name = "offline_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal offlineAcquisitionCost = BigDecimal.ZERO;


    // ================= 3. 全平台匯總指標 (Total = Online + Offline) =================
    @Column(name = "total_gmv", precision = 15, scale = 2)
    private BigDecimal totalGmv = BigDecimal.ZERO;

    @Column(name = "total_orders")
    private Integer totalOrders = 0;

    @Column(name = "total_items_sold")
    private Integer totalItemsSold = 0;

    // 全平台退款
    @Column(name = "total_refund_amount", precision = 15, scale = 2)
    private BigDecimal totalRefundAmount = BigDecimal.ZERO;

    @Column(name = "total_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal totalPureRefundAmount = BigDecimal.ZERO;

    @Column(name = "total_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal totalExchangeDeductionAmount = BigDecimal.ZERO;

    @Column(name = "total_refund_count")
    private Integer totalRefundCount = 0;

    // 全平台收購總成本
    @Column(name = "total_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal totalAcquisitionCost = BigDecimal.ZERO;


    // ================= 4. 平台活躍度指標 (Global) =================
    /** 當日全平台新註冊用戶數 */
    @Column(name = "new_users")
    private Integer newUsers = 0;

    /** 當日全平台新增出售申請數 (散客提交申請的總量，無論是否成交) */
    @Column(name = "new_sell_applications")
    private Integer newSellApplications = 0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}