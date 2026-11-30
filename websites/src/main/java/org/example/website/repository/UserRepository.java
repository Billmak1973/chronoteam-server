package org.example.website.repository;

import org.example.website.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 用戶數據訪問層 (Repository) 介面
 * <p>
 * 繼承 {@link JpaRepository}，提供針對 {@link User} 實體的基礎查詢、權限篩選及關鍵字搜索功能。
 * </p>
 *
 * @author ChronoTeam
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * 根據電子郵件地址查找用戶。
     *
     * @param email 電子郵件地址
     * @return 包含用戶實體的 {@link Optional}
     */
    Optional<User> findByEmail(String email);

    /**
     * 根據用戶名查找用戶。
     * <p>
     * 透過非聚簇索引找到主鍵值後，需要拿著主鍵值再去聚簇索引中查詢完整的行數據。
     * </p>
     *
     * @param username 用戶名
     * @return 包含用戶實體的 {@link Optional}
     */
    Optional<User> findByUsername(String username);

    /**
     * 檢查用戶名是否已經存在於數據庫中。
     * <p>
     * 通常用於用戶註冊或修改用戶名時的防重複校驗。
     * </p>
     *
     * @param username 用戶名
     * @return 若存在則返回 true，否則返回 false
     */
    boolean existsByUsername(String username);

    /**
     * 根據手機號碼查找用戶。
     *
     * @param phone 手機號碼
     * @return 包含用戶實體的 {@link Optional}
     */
    Optional<User> findByPhone(String phone);

    /**
     * 根據角色查詢所有匹配的用戶列表。
     *
     * @param role 用戶角色枚舉 (例如: {@link User.Role#ADMIN})
     * @return 符合該角色的用戶列表
     */
    List<User> findByRole(User.Role role);

    /**
     * 檢查指定的 UID 是否已經存在於數據庫中。
     * <p>
     * 用於確保系統生成的唯一標識符 (UID) 不會發生衝突。
     * </p>
     *
     * @param uid 用戶唯一標識符
     * @return 若存在則返回 true，否則返回 false
     */
    boolean existsByUid(String uid);

    /**
     * 根據關鍵字（用戶名 / 姓名 / 郵箱 / 手機）進行模糊搜索，並支持分頁。
     * <p>
     * 通常用於後台管理系統的「用戶管理」頁面，提供全局搜索功能。
     * </p>
     *
     * @param keyword  搜索關鍵字
     * @param pageable Spring Data 的分頁與排序參數對象
     * @return 符合關鍵字條件的用戶分頁結果
     */
    @Query("SELECT u FROM User u WHERE u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%")
    Page<User> findByKeyword(@Param("kw") String keyword, Pageable pageable);

    /**
     * 根據角色分頁查詢用戶。
     *
     * @param role     用戶角色枚舉
     * @param pageable Spring Data 的分頁與排序參數對象
     * @return 符合該角色的用戶分頁結果
     */
    Page<User> findByRole(User.Role role, Pageable pageable);

    /**
     * 根據關鍵字和角色進行組合篩選，並支持分頁。
     * <p>
     * 通常用於後台管理系統中，管理員先選擇了特定角色（如「銷售人員」），然後再輸入關鍵字進行精確搜索。
     * </p>
     *
     * @param keyword  搜索關鍵字
     * @param role     用戶角色枚舉
     * @param pageable Spring Data 的分頁與 Eskort參數對象
     * @return 符合關鍵字與角色雙重條件的用戶分頁結果
     */
    @Query("SELECT u FROM User u WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role = :role")
    Page<User> findByKeywordAndRole(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    /**
     * 根據用戶名列表批量查詢用戶實體。
     * <p>
     * 通常用於評論區或通知系統中，根據一組用戶名快速加載用戶信息，避免 N+1 查詢問題。
     * </p>
     *
     * @param usernames 用戶名列表
     * @return 匹配的用戶實體列表
     */
    List<User> findByUsernameIn(List<String> usernames);

    @Query("SELECT u FROM User u WHERE u.username LIKE %:keyword% ORDER BY u.username ASC")
    List<User> findByUsernameContainingOrderByUsernameAsc(@Param("keyword") String keyword);

    // =========================================================================
    // 【核心修改】支援帶 storeId 的組合查詢 (通過 JOIN Staff)
    // =========================================================================

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE s.store.storeId = :storeId")
    Page<User> findByStore_StoreId(@Param("storeId") Long storeId, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND s.store.storeId = :storeId")
    Page<User> findByKeywordAndStore_StoreId(@Param("kw") String keyword, @Param("storeId") Long storeId, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE u.role = :role AND s.store.storeId = :storeId")
    Page<User> findByRoleAndStore_StoreId(@Param("role") User.Role role, @Param("storeId") Long storeId, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role = :role AND s.store.storeId = :storeId")
    Page<User> findByKeywordAndRoleAndStore_StoreId(@Param("kw") String keyword, @Param("role") User.Role role, @Param("storeId") Long storeId, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE u.role != :role AND s.store.storeId = :storeId")
    Page<User> findByRoleNotAndStore_StoreId(@Param("role") User.Role role, @Param("storeId") Long storeId, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role != :role AND s.store.storeId = :storeId")
    Page<User> findByKeywordAndRoleNotAndStore_StoreId(@Param("kw") String keyword, @Param("role") User.Role role, @Param("storeId") Long storeId, Pageable pageable);

    // =========================================================================
    // 【核心修改】支援「所有擁有門店歸屬的員工 (store IS NOT NULL)」的查詢方法
    // =========================================================================

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE s.store IS NOT NULL")
    Page<User> findByStoreIsNotNull(Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND s.store IS NOT NULL")
    Page<User> findByKeywordAndStoreIsNotNull(@Param("kw") String keyword, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE u.role = :role AND s.store IS NOT NULL")
    Page<User> findByRoleAndStoreIsNotNull(@Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role = :role AND s.store IS NOT NULL")
    Page<User> findByKeywordAndRoleAndStoreIsNotNull(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE u.role != :role AND s.store IS NOT NULL")
    Page<User> findByRoleNotAndStoreIsNotNull(@Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role != :role AND s.store IS NOT NULL")
    Page<User> findByKeywordAndRoleNotAndStoreIsNotNull(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    // =========================================================================
    // 【核心修改】支援「沒有門店歸屬的員工 (store IS NULL 或 無 Staff 記錄)」的查詢方法
    // =========================================================================

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE s.id IS NULL OR s.store IS NULL")
    Page<User> findByStoreIsNull(Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND (s.id IS NULL OR s.store IS NULL)")
    Page<User> findByKeywordAndStoreIsNull(@Param("kw") String keyword, Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE u.role = :role AND (s.id IS NULL OR s.store IS NULL)")
    Page<User> findByRoleAndStoreIsNull(@Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role = :role AND (s.id IS NULL OR s.store IS NULL)")
    Page<User> findByKeywordAndRoleAndStoreIsNull(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE u.role != :role AND (s.id IS NULL OR s.store IS NULL)")
    Page<User> findByRoleNotAndStoreIsNull(@Param("role") User.Role role, Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN Staff s ON u.id = s.user.id WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role != :role AND (s.id IS NULL OR s.store IS NULL)")
    Page<User> findByKeywordAndRoleNotAndStoreIsNull(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    /**
     * 根據角色分頁查詢「非該角色」的用戶。
     *
     * @param role     用戶角色枚舉
     * @param pageable Spring Data 的分頁與排序參數對象
     * @return 符合條件的用戶分頁結果
     */
    @Query("SELECT u FROM User u WHERE u.role != :role")
    Page<User> findByRoleNot(@Param("role") User.Role role, Pageable pageable);

    /**
     * 根據關鍵字和「非特定角色」進行組合篩選，並支持分頁。
     *
     * @param keyword  搜索關鍵字
     * @param role     用戶角色枚舉
     * @param pageable Spring Data 的分頁與排序參數對象
     * @return 符合關鍵字且角色不匹配的用戶分頁結果
     */
    @Query("SELECT u FROM User u WHERE (u.username LIKE %:kw% OR u.name LIKE %:kw% OR u.email LIKE %:kw% OR u.phone LIKE %:kw%) AND u.role != :role")
    Page<User> findByKeywordAndRoleNot(@Param("kw") String keyword, @Param("role") User.Role role, Pageable pageable);

    List<User> findByRoleNot(User.Role role);

    /**
     * 按用戶名模糊搜索（LOWER 保證忽略大小寫），Pageable 限制返回數量
     */
    @Query("SELECT u FROM User u WHERE LOWER(u.username) LIKE LOWER(CONCAT('%', :kw, '%')) ORDER BY u.username ASC")
    List<User> searchByUsernameLike(@Param("kw") String kw, Pageable pageable);

    /**
     * 按手機號碼模糊搜索
     */
    @Query("SELECT u FROM User u WHERE u.phone LIKE CONCAT('%', :kw, '%') ORDER BY u.username ASC")
    List<User> searchByPhoneLike(@Param("kw") String kw, Pageable pageable);

    /**
     * 統計指定時間範圍內、指定角色的新增用戶數
     * 使用 >= start AND < end 半閉區間，避免跨日邊界重複計算
     */
    @Query("SELECT COUNT(u) FROM User u WHERE u.role = :role " +
            "AND u.createdAt >= :start AND u.createdAt < :end")
    long countNewUsersByRoleAndPeriod(@Param("role") User.Role role,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end);
}