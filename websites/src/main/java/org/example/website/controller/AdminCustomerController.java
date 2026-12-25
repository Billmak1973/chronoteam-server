package org.example.website.controller;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.website.dto.Result;
import org.example.website.entity.*;
import org.example.website.repository.*;
import org.example.website.security.CustomUserDetails;
import org.example.website.util.PaginationUtils;
import org.example.website.util.UidGenerator;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

import static org.example.website.util.SecurityUtils.isAdmin;

@Controller//標記為 Spring MVC 控制器，通常配合 @ResponseBody 返回數據，或返回視圖（View）。就是返回頁面：參考admin/admin-customers.html
//返回頁面的方法不加 @ResponseBody，返回數據的方法加上 @ResponseBody
@RequestMapping("/admin")
@Tag(name = "後台用戶管理", description = "管理員專屬的用戶列表查詢、賬號創建與權限修改接口")
public class AdminCustomerController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserAddressRepository userAddressRepository;
    private final OfflineStoreRepository offlineStoreRepository;
    private final StaffRepository staffRepository;
    private final FavoriteRepository favoriteRepository;
    private final ViewHistoryRepository viewHistoryRepository;
    private final StockNotificationRepository stockNotificationRepository;
    private final ProductRepository productRepository;

    public AdminCustomerController(UserRepository userRepository, PasswordEncoder passwordEncoder, UserAddressRepository userAddressRepository, OfflineStoreRepository offlineStoreRepository, StaffRepository staffRepository, FavoriteRepository favoriteRepository, ViewHistoryRepository viewHistoryRepository, StockNotificationRepository stockNotificationRepository, ProductRepository productRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userAddressRepository = userAddressRepository;
        this.offlineStoreRepository = offlineStoreRepository;
        this.staffRepository = staffRepository;
        this.favoriteRepository = favoriteRepository;
        this.viewHistoryRepository = viewHistoryRepository;
        this.stockNotificationRepository = stockNotificationRepository;
        this.productRepository = productRepository;
    }

    /**
     * 1. 頁面骨架渲染
     */
    @Hidden // 隱藏純頁面渲染接口，保持 Swagger UI 專注於 REST API
    @GetMapping("/customers")
    public String manageCustomersPage(Model model) {
        return "admin/admin-customers";
    }

    @Operation(summary = "獲取後台用戶分頁列表", description = "支持關鍵字、角色與所屬門店的分頁查詢。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "獲取成功"),
            @ApiResponse(responseCode = "401", description = "未登入或無權限"),
            @ApiResponse(responseCode = "500", description = "服務器內部錯誤")
    })
    @GetMapping("/api/customers/list")
    @ResponseBody
    public ResponseEntity<?> getCustomers(
            @Parameter(description = "當前頁碼 (1-based)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每頁顯示數量", example = "25") @RequestParam(defaultValue = "25") int size,
            @Parameter(description = "搜索關鍵字", example = "test") @RequestParam(required = false) String keyword,
            @Parameter(description = "角色篩選 (可傳入 'STAFF' 代表非顧客)", example = "SALES") @RequestParam(required = false) String role,
            @Parameter(description = "是否篩選有門店歸屬的員工", example = "true") @RequestParam(required = false) Boolean hasStoreNotNull,
            @Parameter(description = "是否篩選沒有門店歸屬的員工", example = "true") @RequestParam(required = false) Boolean hasStoreNull,
            @Parameter(description = "具體門店 ID", example = "1") @RequestParam(required = false) String storeId) {

        int pageIndex = Math.max(0, page - 1);
        Pageable pageable = PageRequest.of(pageIndex, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<User> usersPage;

        try {
            boolean hasKeyword = keyword != null && !keyword.trim().isEmpty();
            boolean hasRole = role != null && !role.trim().isEmpty();
            boolean isStaffFilter = "STAFF".equals(role);
            User.Role targetRole = isStaffFilter ? User.Role.CUSTOMER : (hasRole ? User.Role.valueOf(role) : null);

            boolean hasSpecificStore = false;
            Long specificStoreId = null;
            if (storeId != null && !storeId.trim().isEmpty()) {
                try {
                    specificStoreId = Long.parseLong(storeId);
                    hasSpecificStore = true;
                } catch (NumberFormatException e) { /* 忽略非法值 */ }
            }

            boolean hasStoreNotNullFlag = Boolean.TRUE.equals(hasStoreNotNull);
            boolean hasStoreNullFlag = Boolean.TRUE.equals(hasStoreNull);

            // 【注意】：這裡調用的是我們在 Step 2 中修改過的、基於 JOIN Staff 的 Repository 方法
            if (hasKeyword && hasRole && hasSpecificStore) {
                usersPage = isStaffFilter
                        ? userRepository.findByKeywordAndRoleNotAndStore_StoreId(keyword, targetRole, specificStoreId, pageable)
                        : userRepository.findByKeywordAndRoleAndStore_StoreId(keyword, targetRole, specificStoreId, pageable);
            } else if (hasKeyword && hasSpecificStore) {
                usersPage = userRepository.findByKeywordAndStore_StoreId(keyword, specificStoreId, pageable);
            } else if (hasRole && hasSpecificStore) {
                usersPage = isStaffFilter
                        ? userRepository.findByRoleNotAndStore_StoreId(targetRole, specificStoreId, pageable)
                        : userRepository.findByRoleAndStore_StoreId(targetRole, specificStoreId, pageable);
            } else if (hasSpecificStore) {
                usersPage = userRepository.findByStore_StoreId(specificStoreId, pageable);
            } else if (hasKeyword && hasRole && hasStoreNotNullFlag) {
                usersPage = isStaffFilter
                        ? userRepository.findByKeywordAndRoleNotAndStoreIsNotNull(keyword, targetRole, pageable)
                        : userRepository.findByKeywordAndRoleAndStoreIsNotNull(keyword, targetRole, pageable);
            } else if (hasKeyword && hasStoreNotNullFlag) {
                usersPage = userRepository.findByKeywordAndStoreIsNotNull(keyword, pageable);
            } else if (hasRole && hasStoreNotNullFlag) {
                usersPage = isStaffFilter
                        ? userRepository.findByRoleNotAndStoreIsNotNull(targetRole, pageable)
                        : userRepository.findByRoleAndStoreIsNotNull(targetRole, pageable);
            } else if (hasStoreNotNullFlag) {
                usersPage = userRepository.findByStoreIsNotNull(pageable);
            } else if (hasKeyword && hasRole && hasStoreNullFlag) {
                usersPage = isStaffFilter
                        ? userRepository.findByKeywordAndRoleNotAndStoreIsNull(keyword, targetRole, pageable)
                        : userRepository.findByKeywordAndRoleAndStoreIsNull(keyword, targetRole, pageable);
            } else if (hasKeyword && hasStoreNullFlag) {
                usersPage = userRepository.findByKeywordAndStoreIsNull(keyword, pageable);
            } else if (hasRole && hasStoreNullFlag) {
                usersPage = isStaffFilter
                        ? userRepository.findByRoleNotAndStoreIsNull(targetRole, pageable)
                        : userRepository.findByRoleAndStoreIsNull(targetRole, pageable);
            } else if (hasStoreNullFlag) {
                usersPage = userRepository.findByStoreIsNull(pageable);
            } else if (hasKeyword && hasRole) {
                usersPage = isStaffFilter
                        ? userRepository.findByKeywordAndRoleNot(keyword, targetRole, pageable)//无法解析 'UserRepository' 中的方法 'findByKeywordAndRoleNot'
                        : userRepository.findByKeywordAndRole(keyword, targetRole, pageable);
            } else if (hasKeyword) {
                usersPage = userRepository.findByKeyword(keyword, pageable);
            } else if (hasRole) {
                usersPage = isStaffFilter
                        ? userRepository.findByRoleNot(targetRole, pageable)//无法解析 'UserRepository' 中的方法 'findByRoleNot'
                        : userRepository.findByRole(targetRole, pageable);
            } else {
                usersPage = userRepository.findAll(pageable);
            }
        } catch (Exception e) {
            usersPage = userRepository.findAll(pageable);
        }

        List<User> users = usersPage.getContent();

        // 【新增】批量獲取當前頁用戶的 Staff 信息 (避免 N+1 查詢性能問題)
        List<Long> userIds = users.stream().map(User::getId).collect(Collectors.toList());
        Map<Long, Staff> staffMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            List<Staff> staffs = staffRepository.findByUserIdIn(userIds);
            staffs.forEach(s -> staffMap.put(s.getUser().getId(), s));
        }

        // 批量獲取當前頁用戶的地址信息
        Map<Long, List<UserAddress>> addressMap = new HashMap<>();
        for (User user : users) {
            addressMap.put(user.getId(), userAddressRepository.findByUserOrderByRankingAsc(user));
        }

        // 數據清洗
        List<Map<String, Object>> cleanUsers = users.stream().map(user -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", user.getId());
            item.put("uid", user.getUid());
            item.put("name", user.getName());
            item.put("username", user.getUsername());
            item.put("email", user.getEmail());
            item.put("phone", user.getPhone());
            item.put("role", user.getRole().name());
            item.put("createdAt", user.getCreatedAt());
            item.put("updatedAt", user.getUpdatedAt());

            // 【新增】映射停用狀態相關字段
            item.put("isDeactivated", user.isDeactivated());
            item.put("deactivatedAt", user.getDeactivatedAt());
            item.put("deactivationReason", user.getDeactivationReason());

            // 從 staffMap 中獲取 workPhone 和 store 信息
            Staff staff = staffMap.get(user.getId());//无法解析符号 'getId'
            item.put("workPhone", staff != null ? staff.getWorkPhone() : null);
            item.put("storeId", staff != null && staff.getStore() != null ? staff.getStore().getStoreId() : null);
            item.put("storeName", staff != null && staff.getStore() != null ? staff.getStore().getName() : null);

            // 格式化地址信息為 HTML
            List<UserAddress> addrs = addressMap.get(user.getId());
            if (addrs != null && !addrs.isEmpty()) {
                StringBuilder addrHtml = new StringBuilder();
                for (int i = 0; i < addrs.size(); i++) {
                    UserAddress addr = addrs.get(i);
                    String prefix = (i == 0) ? "<span style='color:var(--gold); font-weight:600;'>主:</span> " :
                            (i == 1) ? "<span style='color:#64748b;'>備:</span> " :
                                    "<span style='color:#64748b;'>" + (i + 1) + ":</span> ";
                    addrHtml.append("<div style='margin-bottom: 4px; white-space: normal;'>")
                            .append(prefix)
                            .append(addr.getFullAddress())
                            .append("</div>");
                }
                item.put("addressesHtml", addrHtml.toString());
            } else {
                item.put("addressesHtml", "<span style='color:#cbd5e1;'>未設置</span>");
            }
            return item;
        }).collect(Collectors.toList());

        Map<String, Object> response = PaginationUtils.buildPageResponse(usersPage, cleanUsers);
        response.put("currentPage", page);
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "創建新賬號 (管理員專用)", description = "管理員手動創建系統賬號，默認密碼為 123456，自動生成唯一 UID。禁止使用 'admin' 作為用戶名。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "創建成功"),
            @ApiResponse(responseCode = "400", description = "參數錯誤、用戶名已存在或觸發安全限制"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員 (Role: ADMIN)"),
            @ApiResponse(responseCode = "500", description = "UID 生成衝突或服務器錯誤")
    })
    @PostMapping("/api/customers/create")
    @ResponseBody
    public ResponseEntity<?> createUser(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "創建賬號請求參數", required = true, content = @Content(schema = @Schema(example = "{\"username\": \"new_staff\", \"role\": \"SALES\", \"storeId\": \"1\", \"workPhone\": \"123456\"}")))
            @RequestBody Map<String, String> payload,
            Authentication authentication) {

        if (authentication == null || !authentication.isAuthenticated() ||
                "anonymousUser".equals(authentication.getPrincipal()) ||
                !(authentication.getPrincipal() instanceof CustomUserDetails userDetails) ||
                userDetails.getRole() != User.Role.ADMIN) {
            return ResponseEntity.status(403).body(Map.of("success", false, "message", "無權操作，僅限管理員 (Role: ADMIN)"));
        }

        String username = payload.get("username");
        String roleStr = payload.get("role");

        if (username == null || username.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "用戶名不能為空"));
        }
        if (userRepository.existsByUsername(username)) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "用戶名已存在"));
        }
        if ("admin".equalsIgnoreCase(username.trim())) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "⛔ 系統安全限制：不能使用 'admin' 作為用戶名！"));
        }

        try {
            User user = new User();
            user.setUsername(username);
            user.setName(username);
            user.setEmail(username + "@chronoteam.internal");
            user.setPhone("0000000000");
            user.setPassword(passwordEncoder.encode("123456"));

            try {
                user.setRole(User.Role.valueOf(roleStr));
            } catch (IllegalArgumentException e) {
                user.setRole(User.Role.CUSTOMER);
            }

            String uid;
            int retries = 0;
            do {
                uid = UidGenerator.nextUid(userRepository.count());
                retries++;
            } while (userRepository.existsByUid(uid) && retries < 5);

            if (userRepository.existsByUid(uid)) {
                return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "UID生成衝突，請重試"));
            }
            user.setUid(uid);

            // 1. 先保存 User
            userRepository.save(user);

            // 2. 【核心修改】：如果是員工角色，則創建對應的 Staff 記錄
            if (user.getRole() != User.Role.CUSTOMER) {
                Staff staff = new Staff();
                staff.setUser(user);

                String storeIdStr = payload.get("storeId");
                if (storeIdStr != null && !storeIdStr.trim().isEmpty()) {
                    try {
                        OfflineStore store = offlineStoreRepository.findById(Long.parseLong(storeIdStr)).orElse(null);
                        staff.setStore(store);
                    } catch (NumberFormatException e) { /* 忽略無效的 storeId */ }
                }

                // 如果前端傳了 workPhone，則設置
                if (payload.containsKey("workPhone") && payload.get("workPhone") != null) {
                    staff.setWorkPhone(payload.get("workPhone"));
                }

                staffRepository.save(staff);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "創建成功，默認密碼為 123456");
            response.put("uid", uid);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "message", "服務器錯誤: " + e.getMessage()));
        }
    }


    @Operation(summary = "修改用戶角色權限", description = "管理員修改指定用戶的角色。系統安全限制：無法修改超級管理員 (admin) 的權限。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "權限更新成功"),
            @ApiResponse(responseCode = "400", description = "用戶不存在、無效的角色類型或觸發安全限制"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員 (Role: ADMIN)"),
            @ApiResponse(responseCode = "500", description = "服務器錯誤")
    })
    @PutMapping("/api/customers/{id}/role")
    @ResponseBody
    public ResponseEntity<?> updateUserRole(
            @Parameter(description = "用戶 ID", required = true, example = "1") @PathVariable Long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "新角色信息", required = true, content = @Content(schema = @Schema(example = "{\"role\": \"APPRAISER\", \"storeId\": \"1\", \"workPhone\": \"123456\"}")))
            @RequestBody Map<String, String> payload,
            Authentication authentication) {

        if (authentication == null || !authentication.isAuthenticated() ||
                "anonymousUser".equals(authentication.getPrincipal()) ||
                !(authentication.getPrincipal() instanceof CustomUserDetails userDetails) ||
                userDetails.getRole() != User.Role.ADMIN) {
            return ResponseEntity.status(403).body(Map.of("success", false, "message", "無權操作，僅限管理員 (Role: ADMIN)"));
        }

        String roleStr = payload.get("role");
        User user = userRepository.findById(id).orElse(null);

        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "用戶不存在"));
        }
        if ("admin".equalsIgnoreCase(user.getUsername())) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "⛔ 系統安全限制：無法修改超級管理員 (admin) 的權限！"));
        }

        try {
            User.Role newRole = User.Role.valueOf(roleStr);
            user.setRole(newRole);

            String storeIdStr = payload.get("storeId");
            String workPhone = payload.get("workPhone");

            // 【核心修改】：根據新角色處理 Staff 記錄
            if (newRole == User.Role.CUSTOMER) {
                // 如果降級為顧客，刪除其 Staff 記錄 (或根據業務需求選擇清空 store)
                staffRepository.findByUserId(user.getId()).ifPresent(staffRepository::delete);
            } else {
                // 如果是員工角色，確保存在 Staff 記錄並更新
                Staff staff = staffRepository.findByUserId(user.getId()).orElse(new Staff());
                staff.setUser(user);

                if (storeIdStr != null && !storeIdStr.trim().isEmpty()) {
                    try {
                        OfflineStore store = offlineStoreRepository.findById(Long.parseLong(storeIdStr)).orElse(null);
                        staff.setStore(store);
                    } catch (NumberFormatException e) {
                        staff.setStore(null);
                    }
                } else {
                    staff.setStore(null);
                }

                if (workPhone != null) {
                    staff.setWorkPhone(workPhone);
                }
                staffRepository.save(staff);
            }

            userRepository.save(user);
            return ResponseEntity.ok(Map.of("success", true, "message", "權限更新成功"));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "無效的角色類型"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "ime", "更新失敗"));
        }
    }


    /**
     * 根據電話或用戶名查找用戶 (用於創建申請時的用戶查找)
     */
    @GetMapping("/api/users/search")
    public ResponseEntity<?> searchUser(
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String username) {

        Optional<User> userOpt = Optional.empty();

        if (phone != null && !phone.trim().isEmpty()) {
            userOpt = userRepository.findByPhone(phone.trim());
        } else if (username != null && !username.trim().isEmpty()) {
            userOpt = userRepository.findByUsername(username.trim());
        } else {
            return ResponseEntity.badRequest().body(Result.error("請提供電話或用戶名"));
        }

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            Map<String, Object> data = new HashMap<>();
            data.put("username", user.getUsername());
            data.put("phone", user.getPhone());
            data.put("name", user.getName());
            return ResponseEntity.ok(Result.okWithData("查找成功", data));
        } else {
            return ResponseEntity.status(404).body(Result.error("未找到匹配的用戶，請檢查輸入是否正確"));
        }
    }

    @Operation(summary = "用戶名自動完成搜索", description = "根據輸入的關鍵字模糊匹配用戶名，返回匹配的用戶列表（用於下拉提示）")
    @GetMapping("/api/users/search-username")
    @ResponseBody
    public ResponseEntity<?> searchUsernamesAutocomplete(@RequestParam String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return ResponseEntity.ok(Result.okWithData("成功", new ArrayList<>()));
        }
        // 調用 Repository 進行模糊查詢
        List<User> users = userRepository.findByUsernameContainingOrderByUsernameAsc(keyword.trim());

        // 轉換為前端需要的簡單 Map 結構
        List<Map<String, String>> result = users.stream().map(u -> {
            Map<String, String> map = new HashMap<>();
            map.put("username", u.getUsername());
            map.put("name", u.getName() != null ? u.getName() : "");
            map.put("phone", u.getPhone() != null ? u.getPhone() : "");
            return map;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(Result.okWithData("成功", result));
    }

    @Operation(summary = "停用或恢復用戶賬號",
            description = "管理員專用：將用戶賬號設置為停用 (isDeactivated=true) 或恢復 (isDeactivated=false)。停用時會自動記錄當前時間與原因，並清除該用戶的喜歡、瀏覽記錄與到貨通知訂閱，同時同步扣減商品的對應計數。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "操作成功"),
            @ApiResponse(responseCode = "400", description = "參數錯誤或用戶不存在"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員 (Role: ADMIN)"),
            @ApiResponse(responseCode = "500", description = "服務器內部錯誤")
    })
    @PutMapping("/api/customers/{id}/deactivation")
    @ResponseBody
    @Transactional // 確保數據庫更新與刪除操作的事務一致性
    public ResponseEntity<?> updateCustomerDeactivationStatus(
            @Parameter(description = "目標用戶的 ID", example = "1", required = true)
            @PathVariable Long id,

            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "包含 isDeactivated (boolean) 和 deactivationReason (String, 停用時必填) 的請求體")
            @RequestBody Map<String, Object> payload,

            @Parameter(hidden = true) Authentication authentication) {

        // 1. 權限校驗：僅限 ADMIN 角色
        if (!isAdmin()) {
            return ResponseEntity.status(403).body(Result.error("無權操作，僅限管理員 (Role: ADMIN)"));
        }

        // 2. 查找用戶
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("用戶不存在，ID: " + id));

        // 3. 解析請求參數
        Boolean isDeactivated = (Boolean) payload.get("isDeactivated");
        if (isDeactivated == null) {
            return ResponseEntity.badRequest().body(Result.error("缺少必要參數: isDeactivated"));
        }

        // 4. 根據狀態執行不同的更新邏輯
        if (isDeactivated) {
            // === 停用賬號邏輯 ===
            String reason = (String) payload.get("deactivationReason");

            // 後端二次校驗：停用時必須提供原因 (防止前端繞過)
            if (reason == null || reason.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Result.error("停用賬號必須填寫原因"));
            }

            // 處理 StockNotification (僅 notified == false 的記錄)
            // 遍歷該用戶未通知的訂閱記錄，對對應商品的 stock_notification_count 原子減 1
            List<StockNotification> notificationsToDecrease = stockNotificationRepository.findByUserAndNotifiedFalse(user);
            for (StockNotification notification : notificationsToDecrease) {
                if (notification.getProduct() != null && notification.getProduct().getProductId() != null) {
                    productRepository.decrementStockNotificationCount(notification.getProduct().getProductId());
                }
            }

            // 處理 Favorite
            // 遍歷該用戶的所有收藏記錄，對對應商品的 favorite_count 原子減 1
            List<Favorite> favoritesToDecrease = favoriteRepository.findByUser(user);
            for (Favorite favorite : favoritesToDecrease) {
                if (favorite.getProduct() != null && favorite.getProduct().getProductId() != null) {
                    productRepository.decrementFavoriteCount(favorite.getProduct().getProductId());
                }
            }

            // 物理刪除該用戶的關聯隱私/非必要數據
            favoriteRepository.deleteByUser(user);             // 刪除所有喜歡
            viewHistoryRepository.deleteByUser(user);          // 刪除所有瀏覽記錄
            stockNotificationRepository.deleteByUser(user);    // 刪除所有到貨通知訂閱

            // 更新用戶狀態
            user.setDeactivated(true);
            user.setDeactivatedAt(java.time.LocalDateTime.now()); // 記錄停用時間
            user.setDeactivationReason(reason.trim()); // 記錄停用原因

        } else {
            // === 恢復賬號邏輯 ===
            user.setDeactivated(false);
            user.setDeactivatedAt(null); // 清空停用時間
            user.setDeactivationReason(null); // 清空停用原因
            // 注意：恢復賬號時，之前刪除的記錄不會恢復，這符合「停用即清理」的業務邏輯
        }

        // 5. 保存更新 (由於有 @Transactional，上面的 delete/update 和這裡的 save 會在同一事務中提交)
        userRepository.save(user);

        String actionText = isDeactivated ? "停用並清理數據" : "恢復";
        return ResponseEntity.ok(Result.ok("賬號已成功" + actionText));
    }
}