package org.example.website.repository;

import org.example.website.entity.SellApplication;
import org.example.website.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 出售申請數據訪問層 (Repository) 介面
 * <p>
 * 繼承 {@link JpaRepository} 以獲得基礎的 CRUD 操作能力，
 * 並提供針對 {@link SellApplication} 實體的自定義查詢方法。
 * </p>
 *
 * @author ChronoTeam
 */
@Repository
public interface SellApplicationRepository extends JpaRepository<SellApplication, Long> {

    /**
     * 根據用戶名查詢該用戶的所有出售申請記錄，並按創建時間降序排列。
     * <p>
     * 通常用於用戶個人中心的「我的出售申請」列表展示。
     * </p>
     *
     * @param username 用戶名
     * @return 按創建時間倒序排列的出售申請列表
     */
    List<SellApplication> findByUser_UsernameOrderByCreatedAtDesc(String username);


    List<SellApplication> findByUserAndStatus(User user, SellApplication.ApplicationStatus status);


    /**
     * 獲取指定用戶所有不重複的 storeId (用於填充篩選下拉框)
     */
    @Query("SELECT DISTINCT s.storeId FROM SellApplication s WHERE s.user.username = :username AND s.storeId IS NOT NULL AND s.storeId != ''")
    List<String> findDistinctStoreIdsByUser_Username(@Param("username") String username);

    /**
     * 支持動態篩選的查詢方法 (新增日期與價格篩選)
     */
    @Query("SELECT s FROM SellApplication s WHERE s.user.username = :username " +
            "AND s.transactionMode = :mode " +
            "AND (:storeId IS NULL OR s.storeId = :storeId) " +
            "AND (:status IS NULL OR s.status = :status) " +
            "AND (:completedAtStart IS NULL OR s.completedAt >= :completedAtStart) " +
            "AND (:completedAtEnd IS NULL OR s.completedAt <= :completedAtEnd) " +
            "AND (:finalPriceMode IS NULL OR " +
            "   (:finalPriceMode = 'gt' AND s.finalPrice > :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'lt' AND s.finalPrice < :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'eq' AND s.finalPrice = :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'between' AND s.finalPrice >= :finalPriceVal1 AND s.finalPrice <= :finalPriceVal2)" +
            ") " +
            "ORDER BY s.createdAt DESC")
    Page<SellApplication> findByFilters(
            @Param("username") String username,
            @Param("mode") SellApplication.TransactionMode mode,
            @Param("storeId") String storeId,
            @Param("status") SellApplication.ApplicationStatus status,
            @Param("completedAtStart") java.time.LocalDateTime completedAtStart,
            @Param("completedAtEnd") java.time.LocalDateTime completedAtEnd,
            @Param("finalPriceMode") String finalPriceMode,
            @Param("finalPriceVal1") java.math.BigDecimal finalPriceVal1,
            @Param("finalPriceVal2") java.math.BigDecimal finalPriceVal2,
            org.springframework.data.domain.Pageable pageable
    );

    /**
     * 計算符合當前篩選條件 且 狀態為 COMPLETED 的最終成交總額
     */
    @Query("SELECT COALESCE(SUM(s.finalPrice), 0) FROM SellApplication s WHERE s.user.username = :username " +
            "AND s.transactionMode = :mode " +
            "AND s.status = 'COMPLETED' " +
            "AND (:storeId IS NULL OR s.storeId = :storeId) " +
            "AND (:completedAtStart IS NULL OR s.completedAt >= :completedAtStart) " +
            "AND (:completedAtEnd IS NULL OR s.completedAt <= :completedAtEnd) " +
            "AND (:finalPriceMode IS NULL OR " +
            "   (:finalPriceMode = 'gt' AND s.finalPrice > :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'lt' AND s.finalPrice < :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'eq' AND s.finalPrice = :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'between' AND s.finalPrice >= :finalPriceVal1 AND s.finalPrice <= :finalPriceVal2)" +
            ")")
    java.math.BigDecimal sumCompletedFinalPriceByFilters(
            @Param("username") String username,
            @Param("mode") SellApplication.TransactionMode mode,
            @Param("storeId") String storeId,
            @Param("completedAtStart") java.time.LocalDateTime completedAtStart,
            @Param("completedAtEnd") java.time.LocalDateTime completedAtEnd,
            @Param("finalPriceMode") String finalPriceMode,
            @Param("finalPriceVal1") java.math.BigDecimal finalPriceVal1,
            @Param("finalPriceVal2") java.math.BigDecimal finalPriceVal2
    );

    @Query("SELECT COALESCE(SUM(s.finalPrice), 0) FROM SellApplication s " +
            "WHERE s.user.username = :username " +
            "AND s.transactionMode = :mode " +
            "AND s.status = 'COMPLETED'")
    java.math.BigDecimal sumCompletedFinalPriceByUserAndStatus(
            @Param("username") String username,
            @Param("mode") SellApplication.TransactionMode mode
    );

    /**
     * 獲取所有出現過的商店 ID (去重)
     */
    @Query("SELECT DISTINCT s.storeId FROM SellApplication s WHERE s.storeId IS NOT NULL AND s.storeId != ''")
    List<String> findDistinctStoreIds();

    /**
     * 獲取所有出現過的品牌 (去重並排序)
     */
    @Query("SELECT DISTINCT s.brand FROM SellApplication s WHERE s.brand IS NOT NULL AND s.brand != '' ORDER BY s.brand ASC")
    List<String> findDistinctBrands();

    @Query("SELECT s FROM SellApplication s " +
            "WHERE (:buyerUsername IS NULL OR s.user.username = :buyerUsername) " +
            "AND (:brand IS NULL OR s.brand = :brand) " +
            "AND (:mode IS NULL OR s.transactionMode = :mode) " +
            "AND (:status IS NULL OR s.status = :status) " +
            "AND (:condition IS NULL OR s.condition = :condition) " +
            "AND (:storeId IS NULL OR s.storeId = :storeId) " +
            // 【修改處】：匹配 appointmentDate 字段
            "AND (:appointmentDateStart IS NULL OR s.appointmentDate >= :appointmentDateStart) " +
            "AND (:appointmentDateEnd IS NULL OR s.appointmentDate <= :appointmentDateEnd) " +
            "AND (:finalPriceMode IS NULL OR " +
            "   (:finalPriceMode = 'gt' AND s.finalPrice > :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'lt' AND s.finalPrice < :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'eq' AND s.finalPrice = :finalPriceVal1) OR " +
            "   (:finalPriceMode = 'between' AND s.finalPrice >= :finalPriceVal1 AND s.finalPrice <= :finalPriceVal2)" +
            ") " +
            "ORDER BY s.createdAt DESC")
    Page<SellApplication> findAdminFilters(
            @Param("buyerUsername") String buyerUsername,
            @Param("brand") String brand,
            @Param("mode") SellApplication.TransactionMode mode,
            @Param("status") SellApplication.ApplicationStatus status,
            @Param("condition") String condition,
            @Param("storeId") String storeId,
            // 【修改處】：參數類型改為 LocalDate
            @Param("appointmentDateStart") LocalDate appointmentDateStart,
            @Param("appointmentDateEnd") LocalDate appointmentDateEnd,
            @Param("finalPriceMode") String finalPriceMode,
            @Param("finalPriceVal1") BigDecimal finalPriceVal1,
            @Param("finalPriceVal2") BigDecimal finalPriceVal2,
            Pageable pageable
    );

    /**
     * 統計今日新增的出售申請數量
     * 使用 FUNCTION('DATE', s.createdAt) 兼容 MySQL/MariaDB 提取日期部分進行比較
     * 注意s大小寫
     */
    @Query("SELECT COUNT(s) FROM SellApplication s WHERE FUNCTION('DATE', s.createdAt) = :today")
    long countByCreatedAtToday(LocalDate today);

    /**
     * 根據狀態統計數量
     * @param status 申請狀態 (例如: APPRAISING)
     * @return 該狀態下的記錄總數
     */
    long countByStatus(SellApplication.ApplicationStatus status);

    @Query("SELECT COUNT(s) FROM SellApplication s WHERE s.createdAt >= :start AND s.createdAt < :end AND s.storeId = :storeId")
    long countByCreatedAtTodayAndStoreId(@Param("start") LocalDateTime start,
                                         @Param("end") LocalDateTime end,
                                         @Param("storeId") String storeId);

    long countByStatusAndStoreId(SellApplication.ApplicationStatus status, String storeId);


    /**
     * 根據門店 ID 列表和日期範圍，統計每日的申請數量
     * 返回格式: Object[] { storeId (String), date (LocalDate), count (Long) }
     */
    @Query("SELECT s.storeId, FUNCTION('DATE', s.createdAt), COUNT(s) " +
            "FROM SellApplication s " +
            "WHERE s.storeId IN :storeIds " +
            "AND s.createdAt >= :start " +
            "AND s.createdAt < :endPlusOne " + // 注意：結束時間要加一天，才能包含當天
            "GROUP BY s.storeId, FUNCTION('DATE', s.createdAt)")
    List<Object[]> findDailyCountsByStoreIds(
            @Param("storeIds") List<String> storeIds,
            @Param("start") LocalDateTime start,
            @Param("endPlusOne") LocalDateTime endPlusOne
    );
}