package org.example.website.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.website.dto.Result;
import org.example.website.entity.*;
import org.example.website.repository.*;
import org.example.website.security.CustomUserDetails;
import org.example.website.service.*;
import org.example.website.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/review")
@Tag(name = "評論管理", description = "商品評論、回覆、點讚、置頂及審核相關接口")
public class ReviewController {

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final ReviewReactionService reactionService;
    private final UserRepository userRepository; //  用於樓中樓回覆時獲取用戶實體
    private final ReviewReactionRepository reviewReactionRepository;
    private final NotificationRepository notificationRepository;
    private final UserBlockService userBlockService;
    private final UserBlockRepository userBlockRepository;
    private final ReviewArchiveRepository reviewArchiveRepository;
    private final AdminPenaltyService adminPenaltyService;
    private final NotificationService notificationService;
    private final NotificationPushService pushService;
    private final AfterSalesRequestItemRepository afterSalesRequestItemRepository; // 新增字段

    //  構造函數注入所有依賴
    public ReviewController(ReviewRepository reviewRepository,
                            OrderRepository orderRepository,
                            ProductRepository productRepository,
                            ReviewReactionService reactionService,
                            UserRepository userRepository,
                            ReviewReactionRepository reviewReactionRepository,
                            NotificationRepository notificationRepository,
                            UserBlockService userBlockService,
                            UserBlockRepository userBlockRepository,
                            ReviewArchiveRepository reviewArchiveRepository,
                            AdminPenaltyService adminPenaltyService, NotificationService notificationService, NotificationPushService pushService, AfterSalesRequestItemRepository afterSalesRequestItemRepository
    ) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.reactionService = reactionService;
        this.userRepository = userRepository;
        this.reviewReactionRepository = reviewReactionRepository;
        this.notificationRepository = notificationRepository;
        this.userBlockService = userBlockService;
        this.userBlockRepository = userBlockRepository;
        this.reviewArchiveRepository = reviewArchiveRepository;
        this.adminPenaltyService = adminPenaltyService;
        this.notificationService = notificationService;
        this.pushService = pushService;
        this.afterSalesRequestItemRepository = afterSalesRequestItemRepository;
    }


    /**
     * 核心修復：權限校驗基於 user_type (Role == ADMIN)，而非用戶名是否等於 "admin"
     * CustomUserDetails 在登入時已從數據庫載入 Role 枚舉，直接判斷，零查庫開銷
     */
    private boolean isAdmin(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())
                && authentication.getPrincipal() instanceof CustomUserDetails userDetails
                && userDetails.getRole() == User.Role.ADMIN;
    }

    @Operation(
            summary = "提交評論或回覆",
            description = "支援根評論與樓中樓回覆。若為富文本將自動進行 XSS 清理。管理員可繞過訂單校驗直接發表官方備註。採用扁平化兩層結構，所有樓中樓的 parentId 均指向根評論。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "提交成功"),
            @ApiResponse(responseCode = "400", description = "參數錯誤、內容為空、已評價過或被禁言"),
            @ApiResponse(responseCode = "401", description = "未登入"),
            @ApiResponse(responseCode = "403", description = "被管理員永久拉黑")
    })
    @PostMapping("/submit")
    public ResponseEntity<Result> submitReview(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "評論數據。根評論必填: productId, content, rating, orderNo。回覆選填: parentId (欲回覆的評論ID), replyToUser",
                    required = true
            )
            @RequestBody Map<String, Object> request,
            Authentication authentication) {
        try {
            // 1. 先驗證認證狀態
            if (authentication == null || !authentication.isAuthenticated()
                    || "anonymousUser".equals(authentication.getPrincipal())) {
                return ResponseEntity.status(401).body(Result.error("請先登入"));
            }

            String username = authentication.getName();

            // ================= 新增：檢查管理員全局禁言 =================
            var activeBan = adminPenaltyService.getActiveGlobalBan(username);
            if (activeBan.isPresent()) {
                Map<String, Object> errorData = new HashMap<>();
                errorData.put("banned", true);
                errorData.put("expiresAt", activeBan.get().getEndTime());
                return ResponseEntity.badRequest()
                        .body(new Result(false, "GLOBAL_BAN", errorData));
            }

            // 檢查是否被管理員永久拉黑
            if (adminPenaltyService.isBlacklisted(username)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new Result(false, "BLACKLISTED", "您已被管理員永久拉黑，無法發表評論或回復"));
            }

            // 2. 驗證 productId
            if (request.get("productId") == null) {
                return ResponseEntity.badRequest().body(Result.error("商品ID不能為空"));
            }
            Integer productId = Integer.valueOf(request.get("productId").toString());

            // 3. 驗證並處理 content
            String rawContent = request.get("content") != null ? (String) request.get("content") : null;
            if (rawContent == null || rawContent.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Result.error("回覆內容不能為空"));
            }

            // 【核心修復 1】：使用 Jsoup 清理 HTML
            Safelist safelist = Safelist.relaxed()
                    .addTags("span", "div", "ul", "ol", "li", "u", "s", "font", "b", "i", "strong", "em", "mark")
                    .addAttributes(":all", "style", "class", "id")
                    .addAttributes("span", "style", "class")
                    .addAttributes("div", "style", "class")
                    .addAttributes("font", "color", "size", "face")
                    .addProtocols("img", "src", "https", "http")
                    .preserveRelativeLinks(true);

            String safeHtml = Jsoup.clean(rawContent, safelist);
            String plainText = Jsoup.parse(safeHtml).text();

            if (plainText.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Result.error("回覆內容不能為空"));
            }

            // 智能判斷是否為富文本
            boolean hasRichTextTags = safeHtml.contains("<ul") || safeHtml.contains("<li") ||
                    safeHtml.contains("<b>") || safeHtml.contains("<strong") ||
                    safeHtml.contains("<u>") || safeHtml.contains("<i>") || safeHtml.contains("<em") ||
                    safeHtml.contains("<font") || safeHtml.contains("<span") || safeHtml.contains("<div") ||
                    safeHtml.contains("<s>") || safeHtml.contains("<mark");

            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new RuntimeException("商品不存在"));

            User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("用戶不存在"));

            Review review = new Review();
            review.setUser(user);
            review.setProduct(product);
            review.setContent(plainText);

            if (hasRichTextTags) {
                review.setFormattedContent(safeHtml);
                review.setIsFormatted(true);
            } else {
                review.setFormattedContent(null);
                review.setIsFormatted(false);
            }

            // ==========================================
            // 【核心修改 2】：扁平化兩層樓中樓邏輯
            // ==========================================
            Long inputParentId = request.get("parentId") != null ? Long.valueOf(request.get("parentId").toString()) : null;

            if (inputParentId != null) {
                // ================= 樓中樓回覆邏輯 =================
                Review targetReview = reviewRepository.findById(inputParentId)
                        .orElseThrow(() -> new RuntimeException("要回覆的評論不存在"));

                // 【核心修正】：被回覆者 = 目標評論的作者（單一數據源，不信任前端傳的 ID）
                User targetUserEntity = targetReview.getUser();
                String finalReplyToUsername = targetUserEntity.getUsername();

                Long finalParentId;
                Long replyToReviewId;
                if (targetReview.getParentId() == null) {
                    // 情況 A：回覆根評論（一級回覆）
                    finalParentId = targetReview.getReviewId();
                    replyToReviewId = null;
                } else {
                    // 情況 B：回覆樓中樓（二級回覆）
                    finalParentId = targetReview.getParentId();
                    replyToReviewId = targetReview.getReviewId();
                }

                // 檢查禁言（用真實的被回覆者用戶名）
                if (userBlockService.isBlocked(username, finalReplyToUsername)) {
                    return ResponseEntity.badRequest()
                            .body(Result.error("您已禁言對方，因此無法回復"));
                }

                // 4. 賦值
                review.setParentId(finalParentId);
                review.setReplyToReviewId(replyToReviewId);
                review.setReplyToUser(targetUserEntity);
                review.setOrderNo(null);
                review.setRating(null);

                // 5. 推送通知
                if (!finalReplyToUsername.equals(username)) {
                    try {
                        long newCount = notificationService.getUnreadCount(
                                finalReplyToUsername, NotificationService.TYPE_REVIEW_REPLY);
                        pushService.pushNotificationUpdate(finalReplyToUsername, "REPLY", newCount);
                    } catch (Exception e) {
                        System.err.println("推送回覆通知失敗: " + e.getMessage());
                    }
                }
            } else {
                // ================= 根評論邏輯 =================
                boolean isAdmin = "admin".equals(username) ||
                        (user.getRole() != null && user.getRole() == User.Role.ADMIN);

                if (isAdmin) {
                    review.setOrderNo("ADMIN_COMMENT");
                    review.setRating(null);
                } else {
                    String orderNo = (String) request.get("orderNo");
                    if (request.get("rating") == null) {
                        return ResponseEntity.badRequest().body(Result.error("評分不能為空"));
                    }
                    Double rating = Double.valueOf(request.get("rating").toString());

                    Order order = orderRepository.findByOrderNoAndUser_Username(orderNo, username)
                            .orElseThrow(() -> new RuntimeException("訂單不存在或無權訪問"));

                    if (reviewRepository.findByOrderNoAndProduct_ProductId(orderNo, productId) != null) {
                        return ResponseEntity.badRequest().body(Result.error("您已經評價過該商品"));
                    }

                    review.setOrderNo(orderNo);
                    review.setRating(rating);

                    Integer currentCount = product.getTotalReviewCount();
                    product.setTotalReviewCount(currentCount == null ? 1 : currentCount + 1);
                    BigDecimal currentScore = product.getTotalScore();
                    product.setTotalScore(currentScore == null ? BigDecimal.valueOf(rating) : currentScore.add(BigDecimal.valueOf(rating)));
                    productRepository.save(product);
                }

                // 根評論的關聯字段必須為 null
                review.setParentId(null);
                review.setReplyToReviewId(null);
                review.setReplyToUser(null);

                // 情況 B：這是根評論 -> 檢查是否有 @某人 (TYPE_REVIEW_MENTION)
                java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("@([\\w\\u4e00-\\u9fa5]+)");
                java.util.regex.Matcher matcher = pattern.matcher(plainText);

                while (matcher.find()) {
                    String mentionedUser = matcher.group(1);
                    if (!mentionedUser.equals(username) && userRepository.existsByUsername(mentionedUser)) {
                        try {
                            long newCount = notificationService.getUnreadCount(mentionedUser, NotificationService.TYPE_REVIEW_MENTION);
                            pushService.pushNotificationUpdate(mentionedUser, "MENTION", newCount);
                        } catch (Exception e) {
                            System.err.println("推送提及通知失敗: " + e.getMessage());
                        }
                    }
                }
            }

            // 保存評論到數據庫
            reviewRepository.save(review);

            return ResponseEntity.ok(Result.ok("提交成功"));

        } catch (Exception e) {
            System.err.println(" 提交評論/回覆失敗: " + e.getClass().getName() + " - " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.internalServerError()
                    .body(Result.error("提交失敗: " + (e.getMessage() != null ? e.getMessage() : "未知錯誤")));
        }
    }

    @Operation(
            summary = "獲取樓中樓回覆列表",
            description = "分頁獲取指定根評論下的所有回覆，支援按熱門、最新、最早排序。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "獲取成功"),
            @ApiResponse(responseCode = "400", description = "參數錯誤或評論不存在")
    })
    @GetMapping("/{parentId}/replies")
    public ResponseEntity<?> getReplies(
            @Parameter(description = "根評論的 ID", required = true, example = "1")
            @PathVariable Long parentId,
            @Parameter(description = "當前頁碼 (0-based)", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每頁數量", example = "20")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "排序方式: popular, newest, oldest", example = "popular")
            @RequestParam(defaultValue = "popular") String sort,
            Authentication authentication) {
        try {
            // 根據排序參數構建排序規則
            Sort dynamicSort;
            switch (sort) {
                case "oldest":
                    dynamicSort = Sort.by(Sort.Direction.ASC, "createdAt");
                    break;
                case "newest":
                    dynamicSort = Sort.by(Sort.Direction.DESC, "createdAt");
                    break;
                case "popular":
                default:
                    dynamicSort = Sort.by(
                            Sort.Order.desc("likeCount"),
                            Sort.Order.desc("createdAt")
                    );
                    break;
            }

            Pageable pageable = PageRequest.of(page, size, dynamicSort);
            Page<Review> replies = reviewRepository.findRepliesByParentId(parentId, pageable);

            // 獲取當前登錄用戶名
            String currentUsername = null;
            if (authentication != null && authentication.isAuthenticated()
                    && !"anonymousUser".equals(authentication.getPrincipal())) {
                currentUsername = authentication.getName();
            }
            final String username = currentUsername;

            // 手動提取需要的字段，避免序列化 Hibernate Proxy
            List<Map<String, Object>> resultList = new ArrayList<>();
            for (Review reply : replies.getContent()) {
                Map<String, Object> map = new HashMap<>();
                map.put("id", reply.getReviewId());
                map.put("content", reply.getContent());
                map.put("createdAt", reply.getCreatedAt());
                map.put("likeCount", reply.getLikeCount());
                map.put("dislikeCount", reply.getDislikeCount());
                // 【核心修復】：被回覆者若已註銷，同樣顯示「用戶已註銷」
                User replyToUserEntity = reply.getReplyToUser();
                if (replyToUserEntity != null) {
                    map.put("replyToUser", replyToUserEntity.isDeactivated()
                            ? "用戶已註銷" : replyToUserEntity.getUsername());
                } else {
                    map.put("replyToUser", null);
                }
                map.put("replyToReviewId", reply.getReplyToReviewId()); // 【核心補充】：記錄實際回覆的樓中樓 ID

                // 提取 User 信息（只取需要的字段）
                Map<String, Object> userMap = new HashMap<>();

                // 【核心修改】：檢查樓中樓作者是否已註銷
                boolean isDeactivated = reply.getUser().isDeactivated();
                userMap.put("username", isDeactivated ? "用戶已註銷" : reply.getUser().getUsername());
                userMap.put("isDeactivated", isDeactivated); // 額外返回狀態，方便前端置灰樣式

                map.put("customer", userMap);

                // 查詢當前用戶是否對這條樓中樓點讚/踩
                boolean isLikedByMe = false;
                boolean isDislikedByMe = false;
                if (username != null) {
                    var reactionOpt = reviewReactionRepository.findByReviewIdAndUser_Username(reply.getReviewId(), username);
                    if (reactionOpt.isPresent()) {
                        var reaction = reactionOpt.get();
                        if ("LIKE".equals(reaction.getReactionType())) {
                            isLikedByMe = true;
                        } else if ("DISLIKE".equals(reaction.getReactionType())) {
                            isDislikedByMe = true;
                        }
                    }
                }
                map.put("isLikedByMe", isLikedByMe);       // 發送給前端
                map.put("isDislikedByMe", isDislikedByMe); // 發送給前端

                resultList.add(map);
            }

            Set<String> validMentions = extractAndValidateMentions(resultList);

            Map<String, Object> data = new HashMap<>();
            data.put("replies", resultList);  // 使用手動構建的列表
            data.put("currentPage", page);
            data.put("totalPages", replies.getTotalPages());
            data.put("totalReplies", reviewRepository.countByParentId(parentId));
            data.put("validMentionedUsers", validMentions);

            return ResponseEntity.ok(Result.okWithData("成功", data));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Result.error(e.getMessage()));
        }
    }


    @Operation(
            summary = "修改評論",
            description = "用戶修改自己的評論內容，支援純文本與富文本切換。置頂評論不可修改。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "修改成功"),
            @ApiResponse(responseCode = "400", description = "內容為空或評論為置頂狀態"),
            @ApiResponse(responseCode = "403", description = "無權修改或已被禁言/拉黑")
    })
    @PutMapping("/{id}/update")
    public ResponseEntity<Result> updateReview(
            @Parameter(description = "要修改的評論 ID", required = true, example = "1")
            @PathVariable Long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "包含 content 和 isFormatted 布爾值的請求體", required = true)
            @RequestBody Map<String, Object> request,
            Authentication authentication) {
        try {
            String username = authentication.getName();

            // 獲取前端傳來的內容
            String rawContent = request.get("content") != null ? request.get("content").toString() : null;

            if (rawContent == null || rawContent.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Result.error("評論內容不能為空"));
            }

            Review review = reviewRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("評論不存在"));

            // 检查是否置顶
            if (Boolean.TRUE.equals(review.getPinned())) {
                return ResponseEntity.badRequest()
                        .body(Result.error("置頂評論不能被修改，請先取消置頂"));
            }

            // 權限校驗：只能修改自己的評論
            if (!review.getUser().getUsername().equals(username)) {
                return ResponseEntity.status(403).body(Result.error("無權修改此評論"));
            }

            // 檢查當前用戶是否被管理員全局禁言
            var activeBan = adminPenaltyService.getActiveGlobalBan(username);
            if (activeBan.isPresent()) {
                Map<String, Object> errorData = new HashMap<>();
                errorData.put("banned", true);
                errorData.put("expiresAt", activeBan.get().getEndTime());

                return ResponseEntity.badRequest()
                        .body(new Result(false, "GLOBAL_BAN", errorData));
            }

            // ================= 檢查是否被管理員永久拉黑 =================
            if (adminPenaltyService.isBlacklisted(username)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new Result(false, "BLACKLISTED", "您已被管理員永久拉黑，無法修改評論"));
            }


            // ================= 【核心修改 2】：精準處理「富文本」與「純文本」的轉換 =================

            // 1. 獲取前端傳來的格式標誌 (前端 ReviewCard 會根據 editMode 傳遞 true/false)
            boolean isFormatted = request.containsKey("isFormatted")
                    ? Boolean.parseBoolean(request.get("isFormatted").toString())
                    : true; // 默認視為富文本，兼容舊版前端

            String plainText; // 用於存儲純文本 (搜索、通知、純文本渲染)
            String safeHtml;  // 用於存儲安全的 HTML (富文本渲染)

            if (isFormatted) {
                // 【情況 A / C】：當前為「富文本」模式 (前端傳來的是 HTML 代碼)
                // 包含：富文本 ➡️ 富文本 (保持不變)

                // 配置 Jsoup 白名單，清理 HTML 防止 XSS
                Safelist safelist = Safelist.relaxed()
                        .addTags("span", "div", "ul", "ol", "li", "u", "s", "font", "b", "i", "strong", "em", "mark", "br")
                        .addAttributes(":all", "style", "class", "id")
                        .addAttributes("span", "style", "class")
                        .addAttributes("div", "style", "class")
                        .addAttributes("font", "color", "size", "face")
                        .addProtocols("img", "src", "https", "http")
                        .preserveRelativeLinks(true);

                safeHtml = Jsoup.clean(rawContent, safelist);
                // 提取純文本 (去除所有 HTML 標籤，用於後台搜索和系統通知)
                plainText = Jsoup.parse(safeHtml).text();
            } else {
                // 【情況 B / D】：當前為「純文本」模式 (前端傳來的是純文本字符串)
                // 包含：純文本 ➡️ 純文本 (保持不變)，或 富文本 ➡️ 純文本 (降級)

                // 直接保留原始純文本，確保換行符等格式不丟失 (Jsoup 會吃掉換行符)
                plainText = rawContent.trim();
                // 純文本模式下，不需要存儲 HTML，設為 null 節省空間並避免前端誤用
                safeHtml = null;
            }

            // 2. 校驗純文本是否為空
            if (plainText.isEmpty()) {
                return ResponseEntity.badRequest().body(Result.error("回覆內容不能為空"));
            }

            // 3. 更新 Review 實體的字段
            review.setContent(plainText);           // 始終存儲純文本 (用於後台搜索、系統通知、純文本渲染)
            review.setFormattedContent(safeHtml);   // 富文本存 HTML，純文本存 null
            review.setIsFormatted(isFormatted);     // 更新格式標誌，前端據此決定渲染方式

            // =====================================================================

            reviewRepository.save(review);

            return ResponseEntity.ok(Result.ok("評論修改成功"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Result.error("修改評論失敗: " + e.getMessage()));
        }
    }


    @Operation(
            summary = "刪除評論",
            description = "用戶可刪除自己的評論；管理員可刪除任意違規評論並填寫原因，系統會自動歸檔並通知用戶。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "刪除成功"),
            @ApiResponse(responseCode = "400", description = "評論為置頂狀態"),
            @ApiResponse(responseCode = "403", description = "無權刪除此評論")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Result> deleteReview(
            @Parameter(description = "要刪除的評論 ID", required = true, example = "1")
            @PathVariable Long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "管理員刪除時可選填 deleteReason")
            @RequestBody(required = false) Map<String, String> requestBody,
            Authentication authentication) {
        try {
            String username = authentication.getName();
            Review review = reviewRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("評論不存在"));

            if (Boolean.TRUE.equals(review.getPinned())) {
                return ResponseEntity.badRequest()
                        .body(Result.error("置頂評論不能被刪除，請先取消置頂"));
            }

            // 權限校驗：管理員或評論作者
            if (!review.getUser().getUsername().equals(username) && !isAdmin(authentication)) {
                return ResponseEntity.status(403).body(Result.error("無權刪除此評論"));
            }

            // ==========================================
            //  核心修改：獲取刪除原因 (用戶自行刪除留空，管理員刪除則讀取前端傳來的原因，不再寫死默認值)
            String deleteReason = null;

            // 只有管理員刪除時，才會嘗試從請求體中獲取原因
            if (isAdmin(authentication) && requestBody != null && requestBody.containsKey("deleteReason")) {
                String reasonFromBody = requestBody.get("deleteReason");
                if (reasonFromBody != null && !reasonFromBody.trim().isEmpty()) {
                    deleteReason = reasonFromBody.trim();
                }
            }
            // ==========================================

            // 日誌記錄：方便後續審計 (優化輸出，避免打印 null)
            System.out.println("刪除評論 ID: " + id + ", 操作者: [" + username + "], 原因: " + (deleteReason != null ? deleteReason : "無"));

            // 獲取關聯的商品和評分
            Product product = review.getProduct();
            Double rating = review.getRating();

            // 保存被刪除的內容和用戶名，用於發送通知與歸檔
            String deletedContent = review.getContent();
            User targetUser = review.getUser();
            Long relatedReviewId = review.getReviewId();

            // ==========================================
            // 將評論歸檔到 ReviewArchive (無論是用戶自己刪還是管理員刪，都會執行這裡)
            ReviewArchive archive = new ReviewArchive();
            archive.setOriginalReviewId(relatedReviewId);
            archive.setProductId(product.getProductId());
            archive.setAuthor(targetUser);
            archive.setContent(deletedContent);
            archive.setRating(rating);
            archive.setParentId(review.getParentId());
            archive.setReplyToReviewId(review.getReplyToReviewId());
            archive.setReplyToUser(review.getReplyToUser()); // 現在兩邊都是 User 實體，直接賦值即可
            archive.setOriginalCreatedAt(review.getCreatedAt());
            archive.setOrderNo(review.getOrderNo());
            archive.setFormattedContent(review.getFormattedContent());
            archive.setIsFormatted(review.getIsFormatted());

            // 查找執行刪除操作的 User 實體 (如果是 admin 字符串，需查詢對應 User，若為系統自動刪除可為 null)
            User operatorUser = userRepository.findByUsername(username).orElse(null);
            archive.setDeletedById(operatorUser != null ? operatorUser.getId() : null);

            archive.setDeleteReason(deleteReason);    // 記錄刪除原因 (用戶自刪為 null，管理員刪則為填寫的原因)
            archive.setLikeCountAtDelete(review.getLikeCount());
            archive.setDislikeCountAtDelete(review.getDislikeCount());

            reviewArchiveRepository.save(archive);    // 保存快照到歸檔表
            // ==========================================

            // 1. 刪除評論記錄 (在歸檔之後執行)
            reviewRepository.delete(review);

            // ==========================================
            // 2. 同步更新 Product 的統計數據 (僅針對 普通用戶 的根評論)
            // ==========================================
            // 核心修復：判斷被刪除的評論是否為管理員發表的
            boolean isDeletedReviewByAdmin = "ADMIN_COMMENT".equals(review.getOrderNo()) ||
                    (review.getUser().getRole() != null && review.getUser().getRole() == User.Role.ADMIN);

            // 只有當它是根評論，且【不是】管理員發表的，才去扣除統計數據
            if (product != null && review.getParentId() == null && !isDeletedReviewByAdmin) {
                Integer currentCount = product.getTotalReviewCount();
                if (currentCount != null && currentCount > 0) {
                    product.setTotalReviewCount(currentCount - 1);
                } else {
                    product.setTotalReviewCount(0);
                }

                BigDecimal currentScore = product.getTotalScore();
                if (currentScore != null && rating != null) {
                    BigDecimal deductedScore = currentScore.subtract(BigDecimal.valueOf(rating));
                    if (deductedScore.compareTo(BigDecimal.ZERO) < 0) {
                        deductedScore = BigDecimal.ZERO;
                    }
                    product.setTotalScore(deductedScore);
                }
                productRepository.save(product);
            }

            // 3. 創建系統通知發送給用戶 (僅限管理員刪除時)
            if (isAdmin(authentication)) {
                Notification notification = new Notification();
                notification.setRecipient(targetUser);

                User adminUser = userRepository.findByUsername(username).orElse(null);
                notification.setSender(adminUser);

                notification.setType(Notification.NotificationType.SYSTEM);
                notification.setTitle("您的評論已被移除");
                notification.setContent("管理員對您的評論進行了處理。");
                notification.setDeletedContent(deletedContent); // 存儲原文
                notification.setDeleteReason(deleteReason);     // 存儲原因 (如果管理員沒填則為 null，前端會自動隱藏該區塊)
                notification.setRelatedReviewId(relatedReviewId);
                // createdAt 由 @CreationTimestamp 自動處理

                notificationRepository.save(notification);
            }

            return ResponseEntity.ok(Result.ok("評論已刪除"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Result.error("刪除評論失敗: " + e.getMessage()));
        }
    }

    @Operation(
            summary = "檢查是否具備評價資格",
            description = "驗證當前登入用戶是否購買並付款了該商品，且該商品未被完全退貨或換貨，且尚未發表過評價。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "檢查完成，返回 canReview 布爾值與 message")
    })
    @GetMapping("/can-review")
    public ResponseEntity<Map<String, Object>> canReview(
            @Parameter(description = "商品 ID", required = true, example = "1")
            @RequestParam Integer productId,
            @Parameter(description = "訂單編號", required = true, example = "ORD-123456")
            @RequestParam String orderNo,
            Authentication authentication) {

        Map<String, Object> response = new HashMap<>();
        String username = authentication.getName();

        try {
            // 1. 獲取訂單並校驗權限
            Order order = orderRepository.findByOrderNoAndUser_Username(orderNo, username).orElse(null);
            if (order == null) {
                response.put("canReview", false);
                response.put("message", "訂單不存在或無權查看");
                return ResponseEntity.ok(response);
            }

            // 2. 基礎狀態校驗：訂單不能是取消狀態，且必須已付款（或處於部分退款狀態）
            // 注意：這裡不再直接攔截 PARTIALLY_REFUNDED，而是交給後面的商品邏輯判斷
            if (order.getStatus() == Order.OrderStatus.CANCELLED) {
                response.put("canReview", false);
                response.put("message", "訂單已取消，無法評價");
                return ResponseEntity.ok(response);
            }

            Order.PaymentStatus paymentStatus = order.getPaymentStatus();
            boolean isPaidOrPartiallyRefunded = (paymentStatus == Order.PaymentStatus.PAID_SIMULATED ||
                    paymentStatus == Order.PaymentStatus.PAID_REAL ||
                    paymentStatus == Order.PaymentStatus.PAID_OFFLINE ||
                    paymentStatus == Order.PaymentStatus.PARTIALLY_REFUNDED);

            // 如果是全額退款 (REFUNDED)，理論上所有商品都退了，但為了嚴謹，我們也放入下面的商品級檢查邏輯
            // 如果是未付款，直接拒絕
            if (paymentStatus == Order.PaymentStatus.UNPAID || paymentStatus == Order.PaymentStatus.PENDING_OFFLINE) {
                response.put("canReview", false);
                response.put("message", "訂單未付款，不能評價");
                return ResponseEntity.ok(response);
            }

            // 3. 在訂單中找到對應的商品明細 (OrderItem)
            OrderItem targetItem = order.getItems().stream()
                    .filter(item -> item.getProduct().getProductId().equals(productId))
                    .findFirst()
                    .orElse(null);

            if (targetItem == null) {
                response.put("canReview", false);
                response.put("message", "該訂單中未找到此商品");
                return ResponseEntity.ok(response);
            }

            // 4. 檢查是否已經評價過 (防止重複評價)
            Review existingReview = reviewRepository.findByOrderNoAndProduct_ProductId(orderNo, productId);
            if (existingReview != null) {
                response.put("canReview", false);
                response.put("message", "已評價");
                response.put("reviewed", true);
                return ResponseEntity.ok(response);
            }

            // 5. 【核心邏輯】檢查該商品的售後狀態
            // 計算該 OrderItem 已經成功完成 (COMPLETED) 的退貨或換貨總數量
            Integer completedReturnQty = afterSalesRequestItemRepository
                    .sumCompletedReturnQuantityByOrderItemId(targetItem.getOrderItemId());

            // 如果 已退/換數量 >= 購買總數量，說明該商品已經全部處理完了，不能評價
            if (completedReturnQty >= targetItem.getQuantity()) {
                response.put("canReview", false);
                response.put("message", "該商品已全額退貨或換貨，無法評價");
                return ResponseEntity.ok(response);
            }

            // 6. 通過所有檢查
            response.put("canReview", true);
            response.put("message", "可以評價");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            response.put("canReview", false);
            response.put("message", "檢查失敗: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.ok(response);
        }
    }

    /**
     * 點讚
     */
    @Operation(summary = "點讚評論", description = "對指定評論進行點讚或取消點讚操作。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "操作成功"),
            @ApiResponse(responseCode = "401", description = "未登入")
    })
    @PostMapping("/{reviewId}/like")
    public ResponseEntity<Map<String, Object>> likeReview(
            @Parameter(description = "評論 ID", required = true, example = "1")
            @PathVariable Long reviewId,
            Principal principal) {

        if (principal == null) {
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "請先登入");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }

        String username = principal.getName();
        Map<String, Object> result = reactionService.toggleLike(reviewId, username);

        HttpStatus status = result.get("success").equals(true) ?
                HttpStatus.OK : HttpStatus.BAD_REQUEST;

        return ResponseEntity.status(status).body(result);
    }

    @Operation(summary = "踩評論", description = "對指定評論進行踩或取消踩操作。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "操作成功"),
            @ApiResponse(responseCode = "401", description = "未登入")
    })
    @PostMapping("/{reviewId}/dislike")
    public ResponseEntity<Map<String, Object>> dislikeReview(
            @Parameter(description = "評論 ID", required = true, example = "1")
            @PathVariable Long reviewId,
            Principal principal) {

        if (principal == null) {
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "請先登入");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }

        String username = principal.getName();
        Map<String, Object> result = reactionService.toggleDislike(reviewId, username);

        HttpStatus status = result.get("success").equals(true) ?
                HttpStatus.OK : HttpStatus.BAD_REQUEST;

        return ResponseEntity.status(status).body(result);
    }


    @Operation(
            summary = "獲取用戶互動記錄",
            description = "獲取我的評論、回覆我的、@我的、我點讚的、點讚我的等互動數據分頁列表。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "獲取成功"),
            @ApiResponse(responseCode = "400", description = "無效的類型參數")
    })
    @GetMapping("/interactions")
    public ResponseEntity<?> getInteractions(
            @Parameter(description = "互動類型: MY, REPLY, MENTION, LIKED_BY_ME, LIKED_ME", example = "MY")
            @RequestParam(defaultValue = "MY") String type,
            @Parameter(description = "當前頁碼 (0-based)", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每頁數量", example = "30")
            @RequestParam(defaultValue = "30") int size,
            Authentication authentication) {

        String username = authentication.getName();
        int maxRecords = 1000;

        if (page * size >= maxRecords) {
            Map<String, Object> emptyData = new HashMap<>();
            emptyData.put("content", new ArrayList<>());
            emptyData.put("totalPages", 34);
            emptyData.put("totalElements", maxRecords);
            emptyData.put("currentPage", page);
            return ResponseEntity.ok(Result.okWithData("success", emptyData));
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Review> resultPage;

        try {
            switch (type) {
                case "MY":
                    resultPage = reviewRepository.findByUser_UsernameOrderByCreatedAtDesc(username, pageable);
                    break;
                case "REPLY":
                    resultPage = reviewRepository.findByReplyToUser_UsernameAndUser_UsernameNotOrderByCreatedAtDesc(username, username, pageable);
                    break;
                case "MENTION":
                    String keyword = "@" + username;
                    resultPage = reviewRepository.findMentions(keyword, username, pageable);
                    break;
                case "LIKED_BY_ME":
                    resultPage = reviewRepository.findReviewsLikedByMe(username, pageable);
                    break;
                case "LIKED_ME":
                    // 特殊處理：返回 Review，實際數據在後面單獨查詢
                    resultPage = Page.empty();
                    break;
                default:
                    return ResponseEntity.badRequest().body(Result.error("無效的類型"));
            }

            List<Map<String, Object>> list = new ArrayList<>();

            // 特殊處理 LIKED_ME
            if ("LIKED_ME".equals(type)) {
                Page<Object[]> likesPage = reviewRepository.findLikesOnMyReviews(username, username, pageable);

                for (Object[] row : likesPage.getContent()) {
                    Review r = (Review) row[0];
                    String likerUsername = (String) row[1];
                    LocalDateTime likeTime = (LocalDateTime) row[2];

                    Map<String, Object> map = new HashMap<>();
                    map.put("id", r.getReviewId());
                    map.put("content", r.getContent());
                    map.put("createdAt", r.getCreatedAt());
                    map.put("rating", r.getRating());
                    map.put("parentId", r.getParentId());
                    map.put("replyToUser", r.getReplyToUser() != null
                            ? r.getReplyToUser().getUsername() : null);
                    map.put("replyToReviewId", r.getReplyToReviewId());
                    map.put("likeCount", r.getLikeCount());
                    map.put("updatedAt", likeTime); // 點贊時間

                    // 點贊者信息
                    Map<String, Object> likerInfo = new HashMap<>();
                    likerInfo.put("username", likerUsername);
                    map.put("customer", likerInfo);

                    Map<String, Object> prodInfo = new HashMap<>();
                    prodInfo.put("id", r.getProduct().getProductId());
                    prodInfo.put("desc", r.getProduct().getDescription());
                    map.put("product", prodInfo);

                    list.add(map);
                }

                // 更新總數
                long actualTotal = likesPage.getTotalElements();
                long displayTotal = Math.min(actualTotal, maxRecords);
                int displayTotalPages = (int) Math.ceil((double) displayTotal / size);

                Map<String, Object> data = new HashMap<>();
                data.put("content", list);
                data.put("totalPages", displayTotalPages);
                data.put("totalElements", displayTotal);
                data.put("currentPage", page);

                return ResponseEntity.ok(Result.okWithData("success", data));
            }

            // 其他類型的原有邏輯
            for (Review r : resultPage.getContent()) {
                Map<String, Object> map = new HashMap<>();
                map.put("id", r.getReviewId());
                map.put("content", r.getContent());
                map.put("createdAt", r.getCreatedAt());
                map.put("rating", r.getRating());
                map.put("parentId", r.getParentId());
                map.put("replyToUser", r.getReplyToUser() != null
                        ? r.getReplyToUser().getUsername() : null);
                map.put("likeCount", r.getLikeCount());
                map.put("updatedAt", r.getCreatedAt());

                Map<String, Object> prodInfo = new HashMap<>();
                prodInfo.put("id", r.getProduct().getProductId());
                prodInfo.put("desc", r.getProduct().getDescription());
                map.put("product", prodInfo);

                Map<String, Object> userInfo = new HashMap<>();

                // 【核心修改】：檢查互動記錄作者是否已註銷
                boolean isDeactivated = r.getUser().isDeactivated();
                userInfo.put("username", isDeactivated ? "用戶已註銷" : r.getUser().getUsername());
                userInfo.put("isDeactivated", isDeactivated); // 額外返回狀態

                map.put("customer", userInfo);

                list.add(map);
            }

            long actualTotal = resultPage.getTotalElements();
            long displayTotal = Math.min(actualTotal, maxRecords);
            int displayTotalPages = (int) Math.ceil((double) displayTotal / size);

            Map<String, Object> data = new HashMap<>();
            data.put("content", list);
            data.put("totalPages", displayTotalPages);
            data.put("totalElements", displayTotal);
            data.put("currentPage", page);

            return ResponseEntity.ok(Result.okWithData("success", data));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Result.error("查詢失敗: " + e.getMessage()));
        }
    }

    @Operation(
            summary = "置頂/取消置頂評論",
            description = "僅管理員可用。每個商品的評論區最多只能置頂 3 條評論。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "操作成功"),
            @ApiResponse(responseCode = "400", description = "已達到置頂數量上限或參數錯誤"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員")
    })
    @PostMapping("/{reviewId}/pin")
    public ResponseEntity<Result> pinReview(
            @PathVariable Long reviewId,
            @RequestBody Map<String, Boolean> request,
            Authentication authentication) {
        try {
            // 1. 權限校驗：必須是 admin
            if (!isAdmin(authentication)) {
                return ResponseEntity.status(403).body(Result.error("無權操作，僅限管理員"));
            }

            // 2. 查找評論
            Review review = reviewRepository.findById(reviewId)
                    .orElseThrow(() -> new RuntimeException("評論不存在"));

            // 3. 更新置頂狀態
            Boolean pinned = request.get("pinned");
            if (pinned != null) {
                //  核心修復：如果要設置為置頂，先檢查該商品已置頂的數量
                if (pinned) {
                    long pinnedCount = reviewRepository.countByProduct_ProductIdAndPinned(review.getProduct().getProductId(), true);
                    if (pinnedCount >= 3) {
                        return ResponseEntity.badRequest().body(Result.error("每個物品的評論區最多只能置頂三條評論，請先取消先前的置頂！"));
                    }
                }

                review.setPinned(pinned);
                reviewRepository.save(review);
                return ResponseEntity.ok(Result.ok(pinned ? "置頂成功" : "已取消置頂"));
            } else {
                return ResponseEntity.badRequest().body(Result.error("參數錯誤"));
            }
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Result.error("操作失敗: " + e.getMessage()));
        }
    }


    @Operation(
            summary = "獲取商品根評論列表",
            description = "分頁獲取商品的根評論，包含評分統計、樓中樓數量統計與當前用戶的點讚狀態。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "獲取成功")
    })
    @GetMapping("/product/{productId}/root")
    public ResponseEntity<?> getRootReviews(
            @Parameter(description = "商品 ID", required = true, example = "1")
            @PathVariable Integer productId,
            @Parameter(description = "當前頁碼 (0-based)", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每頁數量", example = "30")
            @RequestParam(defaultValue = "30") int size,
            @Parameter(description = "排序方式: popular, newest, oldest", example = "popular")
            @RequestParam(defaultValue = "popular") String sort,
            Authentication authentication) {

        // 1. 構建排序規則 (置頂優先)
        Sort dynamicSort;
        switch (sort) {
            case "newest":
                dynamicSort = Sort.by(Sort.Order.desc("pinned"), Sort.Order.desc("createdAt"));
                break;
            case "oldest":
                dynamicSort = Sort.by(Sort.Order.desc("pinned"), Sort.Order.asc("createdAt"));
                break;
            default: // popular
                dynamicSort = Sort.by(Sort.Order.desc("pinned"), Sort.Order.desc("likeCount"), Sort.Order.desc("createdAt"));
                break;
        }
        Pageable pageable = PageRequest.of(page, size, dynamicSort);

        // 2. 查詢根評論
        Page<Review> rootReviewsPage = reviewRepository.findByProduct_ProductIdAndParentIdIsNull(productId, pageable);

        // 3. 統計每條根評論的樓中樓數量 (避免 N+1 問題)
        Map<Long, Long> replyCounts = new HashMap<>();
        for (Review root : rootReviewsPage.getContent()) {
            replyCounts.put(root.getReviewId(), reviewRepository.countByParentId(root.getReviewId()));
        }

        //  4. 獲取當前用戶名 (如果未登錄則為 null)
        String currentUsername = null;
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            currentUsername = authentication.getName();
        }
        final String username = currentUsername; // 用於 lambda 或內部邏輯

        // 5. 手動提取數據，避免 Hibernate 循環引用，並加入點贊狀態
        List<Map<String, Object>> list = new ArrayList<>();
        for (Review r : rootReviewsPage.getContent()) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", r.getReviewId());
            map.put("content", r.getContent());
            map.put("rating", r.getRating());
            map.put("likeCount", r.getLikeCount());
            map.put("dislikeCount", r.getDislikeCount());
            map.put("pinned", r.getPinned());
            map.put("createdAt", r.getCreatedAt());
            map.put("replyCount", replyCounts.getOrDefault(r.getReviewId(), 0L));
            map.put("formattedContent", r.getFormattedContent());
            map.put("isFormatted", r.getIsFormatted());
            map.put("replyToReviewId", r.getReplyToReviewId());

            Map<String, Object> userMap = new HashMap<>();

            // 【核心修改】：檢查根評論作者是否已註銷
            boolean isDeactivated = r.getUser().isDeactivated();
            userMap.put("username", isDeactivated ? "用戶已註銷" : r.getUser().getUsername());
            userMap.put("isDeactivated", isDeactivated); // 額外返回狀態

            map.put("customer", userMap);

            //  6. 檢查當前用戶是否點贊/踩
            boolean isLikedByMe = false;
            boolean isDislikedByMe = false;

            if (username != null) {
                // 查詢當前用戶對這條評論的反應
                // 注意：這裡需要確保 reviewReactionRepository 已經注入到 Controller 中
                var reactionOpt = reviewReactionRepository.findByReviewIdAndUser_Username(r.getReviewId(), username);

                if (reactionOpt.isPresent()) {
                    var reaction = reactionOpt.get();
                    if ("LIKE".equals(reaction.getReactionType())) {
                        isLikedByMe = true;
                    } else if ("DISLIKE".equals(reaction.getReactionType())) {
                        isDislikedByMe = true;
                    }
                }
            }

            map.put("isLikedByMe", isLikedByMe);       // 發送給前端
            map.put("isDislikedByMe", isDislikedByMe); // 發送給前端

            list.add(map);
        }

        Set<String> validMentions = extractAndValidateMentions(list);

        // 7. 構建返回數據並計算平均分
        Map<String, Object> data = new HashMap<>();
        data.put("reviews", list);
        data.put("currentPage", page);
        data.put("totalPages", rootReviewsPage.getTotalPages());
        data.put("totalElements", rootReviewsPage.getTotalElements());
        data.put("validMentionedUsers", validMentions);

        // 核心修復：計算並返回平均分
        Product product = productRepository.findById(productId).orElse(null);
        if (product != null) {
            // 【關鍵修復】：除數必須使用 product.getTotalReviewCount() (只包含普通用戶的評論數)
            // 絕對不能用 rootReviewsPage.getTotalElements() (這會包含管理員的官方備註)
            Integer validReviewCount = product.getTotalReviewCount();
            double avgRating = 0.0;

            // 只有當普通用戶評論數大於 0 且總分不為空時才計算
            if (validReviewCount != null && validReviewCount > 0 && product.getTotalScore() != null) {
                avgRating = product.getTotalScore().doubleValue() / validReviewCount;
            }

            // 保留一位小數 (例如: 4.12 -> 4.1)
            data.put("avgRating", Math.round(avgRating * 10) / 10.0);
            data.put("totalScore", product.getTotalScore());
        } else {
            // 如果商品不存在，返回默認值防止前端報錯
            data.put("avgRating", 0.0);
            data.put("totalScore", 0.0);
        }

        return ResponseEntity.ok(Result.okWithData("成功", data));
    }


    @Operation(
            summary = "管理員恢復已刪除評論",
            description = "從歸檔中恢復評論，並自動恢復商品評分統計。若是樓中樓回覆，會預檢父評論是否存在。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "恢復成功"),
            @ApiResponse(responseCode = "400", description = "評論已存在或父評論已刪除"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員")
    })
    @PostMapping("/restore/{archiveId}")
    @Transactional
    public ResponseEntity<Result> restoreReview(
            @Parameter(description = "歸檔記錄 ID", required = true, example = "1")
            @PathVariable Long archiveId,
            Authentication authentication) {
        try {
            // 1. 驗證管理員權限
            if (!isAdmin(authentication)) {
                return ResponseEntity.status(403).body(Result.error("無權操作，僅限管理員"));
            }

            // 2. 查找歸檔記錄
            ReviewArchive archive = reviewArchiveRepository.findById(archiveId)
                    .orElseThrow(() -> new RuntimeException("歸檔記錄不存在"));

            // 3. 檢查原評論是否已存在（防止重複恢復）
            if (reviewRepository.findById(archive.getOriginalReviewId()).isPresent()) {
                return ResponseEntity.badRequest()
                        .body(Result.error("該評論已經存在，無需恢復"));
            }

            // ==========================================
            // 【核心新增】：檢查樓中樓的父評論是否存在
            // ==========================================
            if (archive.getParentId() != null) {
                boolean parentExists = reviewRepository.existsById(archive.getParentId());
                if (!parentExists) {
                    return ResponseEntity.badRequest()
                            .body(Result.error("無法恢復：該回覆的父評論已被刪除，無法單獨恢復樓中樓回覆！"));
                }
            }
            // ==========================================

            // 4. 判斷是否為「根評論」且「非管理員發表」，若是則需要恢復商品統計數據
            boolean isRootReview = (archive.getParentId() == null);
            boolean isAdminReview = "ADMIN_COMMENT".equals(archive.getOrderNo());

            if (isRootReview && !isAdminReview && archive.getRating() != null) {
                Product product = productRepository.findById(archive.getProductId())
                        .orElseThrow(() -> new RuntimeException("商品不存在"));

                Integer currentCount = product.getTotalReviewCount();
                product.setTotalReviewCount(currentCount == null ? 1 : currentCount + 1);

                BigDecimal currentScore = product.getTotalScore();
                BigDecimal ratingValue = BigDecimal.valueOf(archive.getRating());
                product.setTotalScore(currentScore == null ? ratingValue : currentScore.add(ratingValue));

                productRepository.save(product);
            }

            // ==========================================
            // 5. 恢復評論到 Review 表 (使用原生 SQL 強制復用原 ID)
            // 【核心修復】：徹底刪除 reviewRepository.save()，避免主鍵衝突！
            // ==========================================
            reviewRepository.insertReviewWithOriginalId(
                    archive.getOriginalReviewId(),          // 1. reviewId
                    archive.getOrderNo(),                   // 2. orderNo
                    archive.getAuthor().getId(),            // 3. userId
                    archive.getProductId(),                 // 4. prodId
                    archive.getRating(),                    // 5. rating
                    archive.getContent(),                   // 6. content
                    archive.getParentId(),                  // 7. parentId
                    archive.getReplyToReviewId(),           // 8. replyToReviewId (新增：精準定位樓中樓)
                    archive.getReplyToUser() != null ? archive.getReplyToUser().getId() : null, // 9. replyToUserId (修改：從 User 實體提取 ID)
                    archive.getLikeCountAtDelete() != null ? archive.getLikeCountAtDelete() : 0, // 10. likeCount
                    archive.getDislikeCountAtDelete() != null ? archive.getDislikeCountAtDelete() : 0, // 11. dislikeCount
                    false,                                  // 12. pinned (恢復後默認取消置頂)
                    archive.getFormattedContent(),          // 13. formattedContent
                    archive.getIsFormatted(),               // 14. isFormatted
                    archive.getOriginalCreatedAt()          // 15. createdAt
            );

            // 6. 發送通知給用戶 (動態調整文案)
            Notification notification = new Notification();
            notification.setRecipient(archive.getAuthor());
            notification.setSender(userRepository.findByUsername("admin").orElse(null));
            notification.setType(Notification.NotificationType.SYSTEM);

            String targetType = isRootReview ? "評論" : "回覆";
            notification.setTitle("🎉 您的" + targetType + "已被恢復");
            notification.setContent(
                    "您好，\n\n" +
                            "您之前發表的" + targetType + "已被管理員恢復。\n\n" +
                            "內容：" + archive.getContent() + "\n\n" +
                            "感謝您對社區的貢獻！\n\n" +
                            "ChronoTeam 管理團隊"
            );
            notification.setRead(false);
            notificationRepository.save(notification);

            // 7. 刪除歸檔記錄
            reviewArchiveRepository.delete(archive);

            return ResponseEntity.ok(Result.ok(targetType + "已成功恢復"));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError()
                    .body(Result.error("恢復失敗: " + e.getMessage()));
        }
    }

    @Operation(
            summary = "預檢恢復評論的可行性",
            description = "管理員恢復前檢查父評論是否存在及刪除者信息，防止恢復失敗。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "預檢完成，返回檢查結果"),
            @ApiResponse(responseCode = "403", description = "無權操作，僅限管理員")
    })
    @GetMapping("/restore/{archiveId}/check")
    public ResponseEntity<Result> checkRestore(
            @Parameter(description = "歸檔記錄 ID", required = true, example = "1")
            @PathVariable Long archiveId,
            Authentication authentication) {
        try {
            // 1. 驗證管理員權限
            if (!isAdmin(authentication)) {
                return ResponseEntity.status(403).body(Result.error("無權操作，僅限管理員"));
            }

            // 2. 查找歸檔記錄
            ReviewArchive archive = reviewArchiveRepository.findById(archiveId)
                    .orElseThrow(() -> new RuntimeException("歸檔記錄不存在"));

            Map<String, Object> data = new HashMap<>();

            // 3. 檢查父評論是否存在 (針對樓中樓)
            boolean parentExists = true;
            if (archive.getParentId() != null) {
                parentExists = reviewRepository.existsById(archive.getParentId());
            }
            data.put("parentExists", parentExists);

            // 如果父評論不存在，直接返回，前端會根據此字段直接報錯
            if (!parentExists) {
                return ResponseEntity.ok(Result.okWithData("預檢完成", data));
            }

            // 4. 檢查刪除者是否為 ADMIN
            boolean isDeletedByAdmin = false;
            String deletedByUsername = "未知用戶";

            if (archive.getDeletedById() != null) {
                User deleter = userRepository.findById(archive.getDeletedById()).orElse(null);
                if (deleter != null) {
                    deletedByUsername = deleter.getUsername();
                    if (deleter.getRole() == User.Role.ADMIN) {
                        isDeletedByAdmin = true;
                    }
                }
            } else {
                deletedByUsername = "系統";
            }

            data.put("isDeletedByAdmin", isDeletedByAdmin);
            data.put("deletedByUsername", deletedByUsername);
            data.put("authorUsername", archive.getAuthor() != null ? archive.getAuthor().getUsername() : "未知用戶");

            return ResponseEntity.ok(Result.okWithData("預檢完成", data));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError()
                    .body(Result.error("預檢失敗: " + e.getMessage()));
        }
    }

    /**
     * 從評論內容中提取 @用戶名，並批量驗證哪些是用戶表中真實存在的
     */
    private Set<String> extractAndValidateMentions(List<Map<String, Object>> comments) {
        Set<String> mentionedNames = new HashSet<>();
        // 正則匹配 @後面跟隨的單詞（支持中文、英文、數字、下劃線）
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("@([\\w\\u4e00-\\u9fa5]+)");

        for (Map<String, Object> comment : comments) {
            String content = (String) comment.get("content");
            if (content != null) {
                java.util.regex.Matcher matcher = pattern.matcher(content);
                while (matcher.find()) {
                    mentionedNames.add(matcher.group(1));
                }
            }
        }

        if (mentionedNames.isEmpty()) return Collections.emptySet();

        // 批量查詢數據庫，只返回真實存在的用戶名
        List<User> validUsers = userRepository.findByUsernameIn(new ArrayList<>(mentionedNames));
        return validUsers.stream()
                .map(User::getUsername)
                .collect(Collectors.toSet());
    }
}