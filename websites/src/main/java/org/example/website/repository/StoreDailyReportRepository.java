package org.example.website.repository;

import org.example.website.entity.StoreDailyReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface StoreDailyReportRepository extends JpaRepository<StoreDailyReport, Long> {

    /**
     * 根據門店 ID 和日期查找當日的門店報表
     */
    Optional<StoreDailyReport> findByStore_StoreIdAndReportDate(Long storeId, LocalDate reportDate);

    /**
     * 查詢指定日期的所有門店報表，並預加載 OfflineStore 實體以獲取 name
     * 使用 LEFT JOIN FETCH 防止 N+1 查詢問題
     * LEFT JOIN FETCH s.store:在查詢 StoreDailyReport 的同時，請把與之關聯的 OfflineStore 實體也一起查出來，並直接填充到 s.store 屬性中。
     */
    @Query("SELECT s FROM StoreDailyReport s LEFT JOIN FETCH s.store WHERE s.reportDate =:date ORDER BY s.storeGmv DESC")
    List<StoreDailyReport>findByReportDateWithStore(@Param("date") LocalDate date);


    /**
     * 查詢指定門店在指定日期範圍內的每日營收總和
     */
    @Query("SELECT s.reportDate, SUM(s.storeGmv) FROM StoreDailyReport s WHERE s.store.storeId = :storeId AND s.reportDate BETWEEN :startDate AND :endDate GROUP BY s.reportDate ORDER BY s.reportDate ASC")
    List<Object[]> findStoreDailyRevenueBetween(@Param("storeId") Long storeId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    // 獲取指定門店在指定日期範圍內的每日業務報表
    List<StoreDailyReport> findByStore_StoreIdAndReportDateBetween(Long storeId, LocalDate startDate, LocalDate endDate);

    @Modifying
    @Query("UPDATE StoreDailyReport s SET s.storeNewSellApplications = s.storeNewSellApplications + 1 WHERE s.store.storeId = :storeId AND s.reportDate = :reportDate")
    int incrementStoreNewSellApplications(@Param("storeId") Long storeId, @Param("reportDate") LocalDate reportDate);
    /**
     * 根據門店 ID 列表和日期範圍查詢每日報表
     */
    List<StoreDailyReport> findByStore_StoreIdInAndReportDateBetween(List<Long> storeIds, LocalDate startDate, LocalDate endDate);

    // 根據日期範圍查詢門店日報表（用於收購支出趨勢圖）
    List<StoreDailyReport>findByReportDateBetween(LocalDate startDate, LocalDate endDate);

}