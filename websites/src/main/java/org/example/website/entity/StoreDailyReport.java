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

    // ================= 門店退貨/換貨指標 (核心修改區) =================

    /**
     * 【舊字段/總額】門店當日退貨與換貨抵扣總額 (作為總覽)
     */
    @Column(name = "store_refund_amount", precision = 15, scale = 2)
    private BigDecimal storeRefundAmount = BigDecimal.ZERO;

    /**
     * 門店當日「純退款」總額
     * 用途：專門用於計算「金額退款率」，反映真實的資金流失風險。
     */
    @Column(name = "store_pure_refund_amount", precision = 15, scale = 2)
    private BigDecimal storePureRefundAmount = BigDecimal.ZERO;

    /**
     * 門店當日「換貨抵扣」總額
     * 用途：記錄換貨時舊錶抵扣的金額，屬於銷售折讓，不計入純退款流失。
     */
    @Column(name = "store_exchange_deduction_amount", precision = 15, scale = 2)
    private BigDecimal storeExchangeDeductionAmount = BigDecimal.ZERO;

    /** 門店當日退貨/換貨總件數 (可選：若需細分可拆分為 pureRefundCount 和 exchangeCount) */
    @Column(name = "store_refund_count")
    private Integer storeRefundCount = 0;

    // ================= 門店收購指標 =================
    @Column(name = "store_acquisition_cost", precision = 15, scale = 2)
    private BigDecimal storeAcquisitionCost = BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}