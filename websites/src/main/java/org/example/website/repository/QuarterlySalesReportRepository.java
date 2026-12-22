package org.example.website.repository;

import org.example.website.entity.QuarterlySalesReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * 季度銷售報表數據訪問層 (Repository) 介面
 * <p>
 * 繼承 {@link JpaRepository} 以獲得基礎的 CRUD 操作能力，
 * 主要用於財務維度的季度銷售數據統計與快照管理。
 * </p>
 *
 * @author ChronoTeam
 */
@Repository
public interface QuarterlySalesReportRepository extends JpaRepository<QuarterlySalesReport, Long> {

    /**
     * 根據年份、季度、商品ID、單價、銷售渠道及門店ID查找現有的季度銷售記錄。
     * <p>
     * 【核心業務邏輯】：
     * 1. <b>單價快照機制</b>：同一商品若單價發生改變，會生成一條新的記錄，絕不合併。
     * 2. <b>渠道與門店隔離</b>：線上銷售 (ONLINE/null) 與線下銷售 (OFFLINE/具體門店) 即使單價相同，也會視為不同的統計維度，分別記錄。
     * <br>
     * 此方法用於判斷當前季度、該商品、該單價、該渠道及該門店的記錄是否已存在，
     * 以決定是執行「累加銷量」還是「新建記錄」。
     * </p>
     *
     * @param year          統計年份 (例如: 2024)
     * @param quarter       統計季度 (1, 2, 3, 4)
     * @param productId     商品唯一 ID
     * @param unitPrice     成交單價 (精確到小數點後兩位)
     * @param salesChannel  銷售渠道 ("ONLINE" 或 "OFFLINE")
     * @param storeId       門店 ID (線上訂單通常為 null，線下訂單為具體門店 ID)
     * @return 包含匹配記錄的 {@link Optional}，若無匹配記錄則返回 {@link Optional#empty()}
     */
    Optional<QuarterlySalesReport> findByYearAndQuarterAndProductIdAndUnitPriceAndSalesChannelAndStoreId(
            Integer year,
            Integer quarter,
            Integer productId,
            BigDecimal unitPrice,
            String salesChannel,
            Long storeId
    );

    /**
     * 提取所有不重複的統計年份，按降序排列
     */
    @Query("SELECT DISTINCT q.year FROM QuarterlySalesReport q ORDER BY q.year DESC")
    List<Integer> findDistinctYears();

    /**
     * 提取所有不重複且非空的品牌名稱，按字母升序排列
     */
    @Query("SELECT DISTINCT q.brand FROM QuarterlySalesReport q WHERE q.brand IS NOT NULL AND q.brand <> '' ORDER BY q.brand ASC")
    List<String> findDistinctBrands();


    @Query("SELECT DISTINCT q.productName FROM QuarterlySalesReport q WHERE q.category = :category")
    List<String> findDistinctProductNamesByCategory(@Param("category") String category);

    @Query("SELECT DISTINCT q.productName FROM QuarterlySalesReport q WHERE q.productName IS NOT NULL ORDER BY q.productName ASC")
    List<String> findDistinctProductNames();

     @Query("SELECT DISTINCT q.category FROM QuarterlySalesReport q WHERE q.category IS NOT NULL ORDER BY q.category ASC")
     List<String> findDistinctCategories();

    @Query("SELECT DISTINCT r.salesChannel, r.storeId FROM QuarterlySalesReport r WHERE r.year IN :years")
    List<Object[]> findDistinctChannelsAndStoreIdsByYears(@Param("years") List<Integer> years);

    @Query("SELECT DISTINCT q.year, q.quarter FROM QuarterlySalesReport q WHERE q.year IN :years ORDER BY q.year ASC, q.quarter ASC")
    List<Object[]> findDistinctYearQuartersByYears(@Param("years") List<Integer> years);

    /**
     * 根據年份和季度列表，查詢去重後的渠道和門店ID
     */
    @Query("SELECT DISTINCT r.salesChannel, r.storeId FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years AND r.quarter IN :quarters")
    List<Object[]> findDistinctChannelsAndStoreIdsByYearsAndQuarters(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters
    );

    /**
     * 【最終修復版】根據年份、季度、門店模式及店鋪ID，查詢去重後的品牌與分類
     * 支持 specific 模式下混合篩選：線上總倉 + 指定實體店鋪
     */
    @Query(value = "SELECT DISTINCT brand, category FROM quarterly_sales_report " +
            "WHERE year IN (:years) " +
            "AND (:quarters IS NULL OR quarter IN (:quarters)) " +
            "AND (" +
            "(:storeMode = 'all') OR " +
            "(:storeMode = 'online' AND sales_channel = 'ONLINE') OR " +
            "(:storeMode = 'offline' AND sales_channel = 'OFFLINE') OR " +
            "(:storeMode = 'specific' AND :hasOnline = true AND (sales_channel = 'ONLINE' OR (sales_channel = 'OFFLINE' AND store_id IN (:storeIds)))) OR " +
            "(:storeMode = 'specific' AND :hasOnline = false AND sales_channel = 'OFFLINE' AND store_id IN (:storeIds))" +
            ")", nativeQuery = true)
    List<Object[]> findDistinctBrandsAndCategoriesByFilters(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("storeMode") String storeMode,
            @Param("storeIds") List<Long> storeIds,
            @Param("hasOnline") boolean hasOnline
    );

    /**
     * 【最終修復版】根據年份、季度、門店模式及門店ID，查詢去重後的產品名稱
     * 使用原生 SQL 以避免 Hibernate 6 對 List<Integer> 參數的類型綁定錯誤
     * 支持 specific 模式下混合篩選：線上總倉 + 指定實體店鋪
     */
    @Query(value = "SELECT DISTINCT product_name FROM quarterly_sales_report " +
            "WHERE year IN (:years) " +
            "AND (:quarters IS NULL OR quarter IN (:quarters)) " +
            "AND (" +
            "(:storeMode = 'all') OR " +
            "(:storeMode = 'online' AND sales_channel = 'ONLINE') OR " +
            "(:storeMode = 'offline' AND sales_channel = 'OFFLINE') OR " +
            "(:storeMode = 'specific' AND :hasOnline = true AND (sales_channel = 'ONLINE' OR (sales_channel = 'OFFLINE' AND store_id IN (:storeIds)))) OR " +
            "(:storeMode = 'specific' AND :hasOnline = false AND sales_channel = 'OFFLINE' AND store_id IN (:storeIds))" +
            ")", nativeQuery = true)
    List<String> findDistinctProductNamesByFilters(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("storeMode") String storeMode,
            @Param("storeIds") List<Long> storeIds,
            @Param("hasOnline") boolean hasOnline
    );

    /**
     * 【最終修復版】按年份聚合，支持全平台、純線上、純線下、混合模式
     * 邏輯說明：
     * 1. 通過 filterStores 布林值決定是否啟用門店 ID 過濾，避免 Hibernate 對 List 參數進行 IS NULL 檢查導致類型錯誤。
     * 2. 如果 filterStores 為 false，則忽略 storeIds 列表。
     * 3. 如果 filterStores 為 true，則檢查 r.storeId 是否在列表中，或者 (r.storeId 為 NULL 且我們明確要求包含線上)。
     */
    @Query("SELECT r.year, " +
            "COALESCE(SUM(r.totalAmount), 0), " +
            "COALESCE(SUM(r.quantity), 0) " +
            "FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years " +
            "AND (:channel IS NULL OR r.salesChannel = :channel) " +
            "AND (" +
            "   :filterStores = false OR " +
            "   r.storeId IN :storeIds OR " +
            "   (:includeOnlineWarehouse = true AND r.storeId IS NULL)" +
            ") " +
            "AND (" +
            "   :filterBrands = false OR " + // 情況A: 不限制品牌
            "   r.brand IN :brands" +        // 情況B: 限制指定品牌
            ") " +
            "AND (" +
            "   :filterCategories = false OR " + // 情況C: 不限制分類
            "   r.category IN :categories" +     // 情況D: 限制指定分類
            ") " +
            "GROUP BY r.year ORDER BY r.year ASC")
    List<Object[]> findAggregatedByYearFiltered(
            @Param("years") List<Integer> years,
            @Param("channel") String channel,
            @Param("storeIds") List<Long> storeIds,
            @Param("filterStores") boolean filterStores,
            @Param("includeOnlineWarehouse") boolean includeOnlineWarehouse,
            @Param("brands") List<String> brands,
            @Param("filterBrands") boolean filterBrands,
            @Param("categories") List<String> categories,
            @Param("filterCategories") boolean filterCategories
    );


    /**
     * 【最終修復版】按年+季度聚合
     * 將 :storeIds IS NULL 替換為 :filterStores = false。這解決了 Hibernate 嘗試將 ArrayList 綁定到標量比較運算符時的類型衝突。
     */
    @Query("SELECT r.year, r.quarter, " +
            "COALESCE(SUM(r.totalAmount), 0), " +
            "COALESCE(SUM(r.quantity), 0) " +
            "FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years AND r.quarter IN :quarters " +
            "AND (:channel IS NULL OR r.salesChannel = :channel) " +
            "AND (" +
            "   :filterStores = false OR " +
            "   r.storeId IN :storeIds OR " +
            "   (:includeOnlineWarehouse = true AND r.storeId IS NULL)" +
            ") " +
            "AND (" +
            "   :filterBrands = false OR " +
            "   r.brand IN :brands" +
            ") " +
            "AND (" +
            "   :filterCategories = false OR " +
            "   r.category IN :categories" +
            ") " +
            "GROUP BY r.year, r.quarter ORDER BY r.year ASC, r.quarter ASC")
    List<Object[]> findAggregatedByQuarterFiltered(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("channel") String channel,
            @Param("storeIds") List<Long> storeIds,
            @Param("filterStores") boolean filterStores,
            @Param("includeOnlineWarehouse") boolean includeOnlineWarehouse,
            @Param("brands") List<String> brands,
            @Param("filterBrands") boolean filterBrands,
            @Param("categories") List<String> categories,
            @Param("filterCategories") boolean filterCategories
    );


    /**
     * 【最終修復版】按門店聚合銷售數據
     * 邏輯說明：
     * 1. 通過 filterQuarters 布林值決定是否啟用季度過濾。
     * 2. 通過 filterStores 布林值決定是否啟用門店 ID 過濾。
     * 3. 所有 List 參數在 Controller 層已確保非空，避免 Hibernate 綁定異常。
     */
    @Query("SELECT r.storeId, " +
            "COALESCE(SUM(r.totalAmount), 0), " +
            "COALESCE(SUM(r.quantity), 0) " +
            "FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years " +
            "AND (" +
            "   :filterQuarters = false OR " +
            "   r.quarter IN :quarters" +
            ") " +
            "AND (:channel IS NULL OR r.salesChannel = :channel) " +
            "AND (" +
            "   :filterStores = false OR " +
            "   r.storeId IN :storeIds OR " +
            "   (:includeOnlineWarehouse = true AND r.storeId IS NULL)" +
            ") " +
            "AND (" +
            "   :filterBrands = false OR " +
            "   r.brand IN :brands" +
            ") " +
            "AND (" +
            "   :filterCategories = false OR " +
            "   r.category IN :categories" +
            ") " +
            "GROUP BY r.storeId " +
            "ORDER BY COALESCE(SUM(r.totalAmount), 0) DESC")
    List<Object[]> findAggregatedByStoreFiltered(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("filterQuarters") boolean filterQuarters,
            @Param("channel") String channel,
            @Param("storeIds") List<Long> storeIds,
            @Param("filterStores") boolean filterStores,
            @Param("includeOnlineWarehouse") boolean includeOnlineWarehouse,
            @Param("brands") List<String> brands,
            @Param("filterBrands") boolean filterBrands,
            @Param("categories") List<String> categories,
            @Param("filterCategories") boolean filterCategories
    );

    /**
     * 【最終修復版】按品牌聚合銷售數據
     * 支持全平台/渠道/門店/季度/分類 組合篩選
     */
    @Query("SELECT r.brand, " +
            "COALESCE(SUM(r.totalAmount), 0), " +
            "COALESCE(SUM(r.quantity), 0) " +
            "FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years " +
            "AND (" +
            "   :filterQuarters = false OR " +
            "   r.quarter IN :quarters" +
            ") " +
            "AND (:channel IS NULL OR r.salesChannel = :channel) " +
            "AND (" +
            "   :filterStores = false OR " +
            "   r.storeId IN :storeIds OR " +
            "   (:includeOnlineWarehouse = true AND r.storeId IS NULL)" +
            ") " +
            "AND (" +
            "   :filterBrands = false OR " +
            "   r.brand IN :brands" +
            ") " +
            "AND (" +
            "   :filterCategories = false OR " +
            "   r.category IN :categories" +
            ") " +
            "GROUP BY r.brand " +
            "ORDER BY COALESCE(SUM(r.totalAmount), 0) DESC")
    List<Object[]> findAggregatedByBrandFiltered(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("filterQuarters") boolean filterQuarters,
            @Param("channel") String channel,
            @Param("storeIds") List<Long> storeIds,
            @Param("filterStores") boolean filterStores,
            @Param("includeOnlineWarehouse") boolean includeOnlineWarehouse,
            @Param("brands") List<String> brands,
            @Param("filterBrands") boolean filterBrands,
            @Param("categories") List<String> categories,
            @Param("filterCategories") boolean filterCategories
    );

    /**
     * 【最終修復版】按分類聚合銷售數據
     * 支持全平台/渠道/門店/季度/品牌 組合篩選
     */
    @Query("SELECT r.category, " +
            "COALESCE(SUM(r.totalAmount), 0), " +
            "COALESCE(SUM(r.quantity), 0) " +
            "FROM QuarterlySalesReport r " +
            "WHERE r.year IN :years " +
            "AND (" +
            "   :filterQuarters = false OR " +
            "   r.quarter IN :quarters" +
            ") " +
            "AND (:channel IS NULL OR r.salesChannel = :channel) " +
            "AND (" +
            "   :filterStores = false OR " +
            "   r.storeId IN :storeIds OR " +
            "   (:includeOnlineWarehouse = true AND r.storeId IS NULL)" +
            ") " +
            "AND (" +
            "   :filterBrands = false OR " +
            "   r.brand IN :brands" +
            ") " +
            "AND (" +
            "   :filterCategories = false OR " +
            "   r.category IN :categories" +
            ") " +
            "GROUP BY r.category " +
            "ORDER BY COALESCE(SUM(r.totalAmount), 0) DESC")
    List<Object[]> findAggregatedByCategoryFiltered(
            @Param("years") List<Integer> years,
            @Param("quarters") List<Integer> quarters,
            @Param("filterQuarters") boolean filterQuarters,
            @Param("channel") String channel,
            @Param("storeIds") List<Long> storeIds,
            @Param("filterStores") boolean filterStores,
            @Param("includeOnlineWarehouse") boolean includeOnlineWarehouse,
            @Param("brands") List<String> brands,
            @Param("filterBrands") boolean filterBrands,
            @Param("categories") List<String> categories,
            @Param("filterCategories") boolean filterCategories
    );

}