package org.example.website.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "quarterly_sales_report",
        uniqueConstraints = @UniqueConstraint(columnNames = {"year", "quarter", "product_id", "unit_price", "sales_channel", "store_id"}),
        indexes = {
                @Index(name = "idx_quarterly_year_quarter", columnList = "year, quarter"),
                @Index(name = "idx_quarterly_channel", columnList = "sales_channel"),
                @Index(name = "idx_quarterly_store", columnList = "store_id"),
                @Index(name = "idx_quarterly_brand_category", columnList = "brand, category") // 【新增】加速按品牌和分類聚合查詢 (Treemap 專用)
        }
)
@Data
public class QuarterlySalesReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private Long reportId;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "quarter", nullable = false)
    private Integer quarter;

    @Column(name = "product_id", nullable = false)
    private Integer productId;

    @Column(name = "product_name", length = 200)
    private String productName;

    // ================= 銷售渠道 =================
    @Column(name = "sales_channel", length = 20, nullable = false)
    private String salesChannel; // "ONLINE" 或 "OFFLINE"

    // ================= 門店 ID =================
    @Column(name = "store_id")
    private Long storeId; // 線下專屬，線上為 NULL

    // ================= 銷量與價格 =================
    @Column(name = "unit_price", precision = 15, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "total_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal totalAmount;

    // ================= 退貨統計 =================
    @Column(name = "refund_quantity")
    private Integer refundQuantity = 0;

    @Column(name = "refund_amount", precision = 15, scale = 2)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    // ================= 【核心補充】品牌與分類快照 =================
    @Column(name = "brand", length = 50)
    private String brand;

    @Column(name = "category", length = 50) // 商品分類快照
    private String category;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}