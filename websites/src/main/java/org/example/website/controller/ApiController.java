package org.example.website.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.example.website.dto.LoginRequest;
import org.example.website.dto.RegisterRequest;
import org.example.website.dto.Result;
import org.example.website.entity.Favorite;
import org.example.website.entity.StockNotification;
import org.example.website.entity.User;
import org.example.website.repository.*;
import org.example.website.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "用戶認證", description = "用戶註冊、登入等身份驗證相關接口")
public class ApiController {

    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final FavoriteRepository favoriteRepository;
    private final ViewHistoryRepository viewHistoryRepository;
    private final StockNotificationRepository stockNotificationRepository;
    private final ProductRepository productRepository;

    // 構造函數注入依賴
    public ApiController(UserService userService,
                         AuthenticationManager authenticationManager,
                         UserRepository userRepository, FavoriteRepository favoriteRepository, ViewHistoryRepository viewHistoryRepository, StockNotificationRepository stockNotificationRepository, ProductRepository productRepository) {
        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.favoriteRepository = favoriteRepository;
        this.viewHistoryRepository = viewHistoryRepository;
        this.stockNotificationRepository = stockNotificationRepository;
        this.productRepository = productRepository;
    }

    /**
     * 註冊接口
     */
    @Operation(
            summary = "用戶註冊",
            description = "創建新的用戶帳號。系統會自動校驗用戶名、郵箱和手機號的唯一性。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "註冊成功"),
            @ApiResponse(responseCode = "400", description = "請求參數錯誤，或用戶名/郵箱/手機號已被註冊"),
            @ApiResponse(responseCode = "500", description = "系統內部錯誤")
    })
    @PostMapping("/register")
    public ResponseEntity<Result> register(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "註冊資訊", required = true)
            //  這個註解告訴 Spring：請把前端發來的 JSON Body 自動解析成 RegisterRequest 對象
            @RequestBody @Valid RegisterRequest request) {
        try {
            // 調用 UserService，返回 User 實體
            User user = userService.register(request);
            return ResponseEntity.ok(Result.ok("註冊成功"));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest()
                    .body(Result.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Result.error("系統錯誤，請稍後重試"));
        }
    }

    /**
     * 登入接口
     */
    @Operation(
            summary = "用戶登入",
            description = "驗證用戶名和密碼。驗證成功後，會將認證資訊存入 SecurityContext (建立 Session)。若賬戶已停用則拒絕登入。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "登入成功"),
            @ApiResponse(responseCode = "400", description = "用戶名不存在 (USER_NOT_FOUND)、密碼錯誤 (INVALID_PASSWORD) 或 賬戶已停用 (ACCOUNT_DEACTIVATED)"),
            @ApiResponse(responseCode = "500", description = "系統內部錯誤")
    })
    @PostMapping("/login")
    public ResponseEntity<Result> login(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "登入憑證", required = true)
            @RequestBody @Valid LoginRequest request) {
        try {
            // 1. 查找用戶實體，以便檢查停用狀態
            User user = userRepository.findByUsername(request.getUsername()).orElse(null);

            if (user == null) {
                return ResponseEntity.badRequest().body(Result.error("USER_NOT_FOUND:該用戶名不存在"));
            }

            // 2. 【核心新增】：檢查賬戶是否已被停用/註銷
            if (user.isDeactivated()) {
                // 返回特定錯誤碼，方便前端識別並顯示專屬提示
                return ResponseEntity.badRequest().body(Result.error("ACCOUNT_DEACTIVATED:您的賬戶已被停用，無法登入。"));
            }

            // 3. 用戶名存在且狀態正常，繼續驗證密碼 (Spring Security 會自動調用 CustomUserDetailsService)
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.getUsername(),
                            request.getPassword()
                    )
            );

            // 4. 驗證成功：將認證資訊存入 SecurityContext
            SecurityContextHolder.getContext().setAuthentication(authentication);
            return ResponseEntity.ok(Result.ok("登入成功"));

        } catch (BadCredentialsException e) {
            // 密碼錯誤
            return ResponseEntity.badRequest().body(Result.error("INVALID_PASSWORD:輸入密碼不正確"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Result.error("系統錯誤，請稍後重試"));
        }
    }


    @Operation(summary = "用戶自行註銷賬號",
            description = "當前登錄用戶自行停用賬號。會清除收藏、瀏覽記錄與到貨通知訂閱，並同步扣減商品計數。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "註銷成功"),
            @ApiResponse(responseCode = "400", description = "參數錯誤（未填寫原因）"),
            @ApiResponse(responseCode = "401", description = "未登錄"),
            @ApiResponse(responseCode = "500", description = "服務器內部錯誤")
    })
    @PutMapping("/account/deactivate")
    @ResponseBody
    @Transactional // 確保數據庫更新與刪除操作的事務一致性
    public ResponseEntity<?> deactivateMyAccount(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "包含 deactivationReason (String, 必填) 的請求體")
            @RequestBody Map<String, Object> payload,
            Authentication authentication) {

        // 1. 獲取當前登錄用戶 (無需 isAdmin 校驗)
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(401).body(Result.error("未登錄或會話已過期"));
        }

        String username = authentication.getName();
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("用戶不存在: " + username));

        // 2. 解析並校驗原因
        String reason = (String) payload.get("deactivationReason");
        if (reason == null || reason.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Result.error("註銷賬號必須填寫原因"));
        }

        // 3. 【核心清理 1】：處理 StockNotification (僅 notified == false 的記錄)
        List<StockNotification> notificationsToDecrease = stockNotificationRepository.findByUserAndNotifiedFalse(user);
        for (StockNotification notification : notificationsToDecrease) {
            if (notification.getProduct() != null && notification.getProduct().getProductId() != null) {
                productRepository.decrementStockNotificationCount(notification.getProduct().getProductId());
            }
        }

        // 4. 【核心清理 2】：處理 Favorite
        List<Favorite> favoritesToDecrease = favoriteRepository.findByUser(user);
        for (Favorite favorite : favoritesToDecrease) {
            if (favorite.getProduct() != null && favorite.getProduct().getProductId() != null) {
                productRepository.decrementFavoriteCount(favorite.getProduct().getProductId());
            }
        }

        // 5. 【核心清理 3】：物理刪除該用戶的關聯隱私/非必要數據
        favoriteRepository.deleteByUser(user);             // 刪除所有喜歡
        viewHistoryRepository.deleteByUser(user);          // 刪除所有瀏覽記錄
        stockNotificationRepository.deleteByUser(user);    // 刪除所有到貨通知訂閱

        // 6. 更新用戶狀態
        user.setDeactivated(true);
        user.setDeactivatedAt(java.time.LocalDateTime.now()); // 記錄停用時間
        user.setDeactivationReason(reason.trim()); // 記錄停用原因
        userRepository.save(user);

        return ResponseEntity.ok(Result.ok("賬號已成功註銷"));
    }
}