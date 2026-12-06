package org.example.website.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.website.dto.Result;
import org.example.website.dto.SellApplicationDTO;
import org.example.website.entity.OfflineStore;
import org.example.website.entity.SellApplication;
import org.example.website.entity.StoreDailyReport;
import org.example.website.entity.User;
import org.example.website.repository.OfflineStoreRepository;
import org.example.website.repository.SellApplicationRepository;
import org.example.website.repository.StoreDailyReportRepository;
import org.example.website.repository.UserRepository;
import org.example.website.service.DailyBusinessReportService;
import org.example.website.service.FileStorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

@Controller
@RequestMapping("/sell")
@Tag(name = "出售申請管理", description = "用戶發佈出售申請、查看申請記錄及取消/刪除申請相關接口")
public class SellController {

    private final SellApplicationRepository sellApplicationRepository;
    private final FileStorageService fileStorageService;
    private final ObjectMapper objectMapper;
    private final UserRepository userRepository;
    private final OfflineStoreRepository offlineStoreRepository;
    private final DailyBusinessReportService dailyBusinessReportService;
    private final StoreDailyReportRepository storeDailyReportRepository;

    public SellController(SellApplicationRepository sellApplicationRepository,
                          FileStorageService fileStorageService,
                          ObjectMapper objectMapper,
                          UserRepository userRepository, OfflineStoreRepository offlineStoreRepository, DailyBusinessReportService dailyBusinessReportService, StoreDailyReportRepository storeDailyReportRepository) {
        this.sellApplicationRepository = sellApplicationRepository;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
        this.objectMapper = objectMapper;
        this.offlineStoreRepository = offlineStoreRepository;
        this.dailyBusinessReportService = dailyBusinessReportService;
        this.storeDailyReportRepository = storeDailyReportRepository;
    }

    /**
     * GET: 顯示發佈出售表單頁面
     * 使用 @Hidden 隱藏此接口，因為 Swagger 專注於 REST API，不需要展示頁面渲染路由
     */
    @Hidden
    @GetMapping
    public String showSellForm(Model model, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return "redirect:/"; // 未登入跳轉首頁
        }
        return "sell"; // 返回 sell.html
    }

    /**
     * POST: 提交出售申請（處理圖片上傳）
     */
    @Operation(
            summary = "提交出售申請",
            description = "用戶填寫手錶基礎資訊、成色狀況並上傳多張圖片，提交出售申請。系統將自動處理圖片上傳並將路徑轉為 JSON 存儲。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "申請提交成功", content = @Content(schema = @Schema(implementation = Result.class))),
            @ApiResponse(responseCode = "400", description = "表單驗證失敗或文件上傳失敗"),
            @ApiResponse(responseCode = "401", description = "未登入"),
            @ApiResponse(responseCode = "500", description = "系統內部錯誤")
    })
    @PostMapping("/submit")
    @ResponseBody
    public ResponseEntity<Result> submitSellApplication(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "出售申請表單數據及圖片文件 (multipart/form-data)",
                    required = true
            )
            // 因為包含圖片(MultipartFile)，不能用 @RequestBody，必須用 @ModelAttribute 接收表單數據
            @ModelAttribute @Valid SellApplicationDTO dto,
            Authentication authentication) {

        try {
            // 1. 獲取當前用戶 (核心修改：使用 UserRepository 獲取 User 實體)
            String username = authentication.getName();
            User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("用戶不存在"));

            // 2. 創建出售申請實體
            SellApplication application = new SellApplication();
            application.setUser(user); // 核心修改：設置 User 關聯，不再是 setCustomer
            application.setBrand(dto.getBrand());
            application.setSeries(dto.getSeries());
            application.setModel(dto.getModel());
            application.setPurchaseYear(dto.getPurchaseYear());
            application.setQuantity(dto.getQuantity() != null ? dto.getQuantity() : 1);
            application.setCondition(dto.getCondition());
            application.setFunctionStatus(dto.getFunctionStatus());
            application.setNotes(dto.getNotes());

            // 3. 處理附件列表（轉為 JSON）
            if (dto.getAccessories() != null) {
                application.setAccessories(objectMapper.writeValueAsString(dto.getAccessories()));
            }

            // 4. 處理交易模式
            application.setTransactionMode(SellApplication.TransactionMode.valueOf(dto.getTransactionMode()));

            application.setStoreId(dto.getStoreId());
            application.setAppointmentDate(dto.getAppointmentDate());
            application.setAppointmentTimeSlot(dto.getAppointmentTimeSlot());

            // 5. 上傳圖片
            Map<String, MultipartFile> imageFiles = new HashMap<>();
            if (dto.getImgDial() != null && !dto.getImgDial().isEmpty())
                imageFiles.put("dial", dto.getImgDial());
            if (dto.getImgCaseback() != null && !dto.getImgCaseback().isEmpty())
                imageFiles.put("caseback", dto.getImgCaseback());
            if (dto.getImgCard() != null && !dto.getImgCard().isEmpty())
                imageFiles.put("card", dto.getImgCard());
            if (dto.getImgFlaws() != null && !dto.getImgFlaws().isEmpty())
                imageFiles.put("flaws", dto.getImgFlaws());
            if (dto.getImgExtra() != null && !dto.getImgExtra().isEmpty())
                imageFiles.put("extra", dto.getImgExtra());

            // 生成臨時 ID（用於文件夾命名）
            String tempId = System.currentTimeMillis() + "_" + username;
            Map<String, String> imagePaths = fileStorageService.uploadMultipleImages(imageFiles, tempId);

            // 將圖片路徑轉為 JSON 存儲
            application.setImagePaths(objectMapper.writeValueAsString(imagePaths));

            // 6. 保存到數據庫
            SellApplication saved = sellApplicationRepository.save(application);

            // 7. 增加當日新增出售申請數
            dailyBusinessReportService.incrementNewSellApplications();

            // 如果申請關聯了門店，增加【該門店】的 storeNewSellApplications
            if (saved.getStoreId() != null && !saved.getStoreId().isEmpty()) {
                try {
                    Long storeId = Long.parseLong(saved.getStoreId());
                    LocalDate today = saved.getCreatedAt().toLocalDate();

                    // 嘗試原子更新當天的新增申請數
                    int updatedRows = storeDailyReportRepository.incrementStoreNewSellApplications(storeId, today);

                    // 如果更新行數為 0，說明當天該門店的報表記錄還不存在，需要新建一條
                    if (updatedRows == 0) {
                        OfflineStore store = offlineStoreRepository.findById(storeId)
                                .orElseThrow(() -> new RuntimeException("門店不存在"));

                        StoreDailyReport newReport = new StoreDailyReport();
                        newReport.setStore(store);          // 必須設置，否則違反 uk_store_date 唯一索引或導致 NPE
                        newReport.setReportDate(today);
                        newReport.setStoreNewSellApplications(1);
                        storeDailyReportRepository.save(newReport);
                    }
                } catch (NumberFormatException e) {
                    System.err.println("⚠️ 無效的門店ID格式，無法更新門店新申請數: " + saved.getStoreId());
                } catch (Exception e) {
                    System.err.println("⚠️ 更新門店新申請數失敗: " + e.getMessage());
                    // 注意：這裡不要拋出異常，因為申請已經創建成功，報表統計失敗不應影響主業務流程
                }
            }
            // 8. 返回成功響應 (核心修改：主鍵 getter 從 getId() 改為 getApplicationId())
            Map<String, Object> data = new HashMap<>();
            data.put("sellId", saved.getApplicationId());
            data.put("message", "申請提交成功！我們的鑑定團隊將在 24 小時內聯繫您。");

            return ResponseEntity.ok(Result.okWithData("申請提交成功", data));

        } catch (IOException e) {
            return ResponseEntity.badRequest()
                    .body(Result.error("文件上傳失敗：" + e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError()
                    .body(Result.error("系統錯誤，請稍後重試"));
        }
    }

    @Hidden
    @GetMapping("/my-applications")
    public String myApplications(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String status,
            // 日期篩選參數
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate completedAtStart,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd") java.time.LocalDate completedAtEnd,
            // 價格篩選參數
            @RequestParam(required = false) String finalPriceMode,
            @RequestParam(required = false) java.math.BigDecimal finalPriceVal1,
            @RequestParam(required = false) java.math.BigDecimal finalPriceVal2,
            Model model,
            Authentication authentication) {

        String username = authentication.getName();
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("用戶不存在"));
        model.addAttribute("user", user);

        Pageable pageable = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        SellApplication.ApplicationStatus statusEnum = null;
        if (status != null && !status.trim().isEmpty()) {
            try {
                statusEnum = SellApplication.ApplicationStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) { /* 忽略 */ }
        }

        // 將 LocalDate 轉換為 LocalDateTime (開始為 00:00:00, 結束為 23:59:59)
        java.time.LocalDateTime completedAtStartDt = (completedAtStart != null) ? completedAtStart.atStartOfDay() : null;
        java.time.LocalDateTime completedAtEndDt = (completedAtEnd != null) ? completedAtEnd.atTime(23, 59, 59) : null;

        // 2. 調用支持動態篩選的 Repository 方法
        Page<SellApplication> applications = sellApplicationRepository.findByFilters(
                username,
                SellApplication.TransactionMode.BUYOUT,
                storeId,
                statusEnum,
                completedAtStartDt,
                completedAtEndDt,
                finalPriceMode,
                finalPriceVal1,
                finalPriceVal2,
                pageable
        );

        // 3. 構建門店 Map 和 Options
        Map<String, String> storeMap = new HashMap<>();
        List<Map<String, Object>> storeOptions = new ArrayList<>();
        List<String> userStoreIdStrs = sellApplicationRepository.findDistinctStoreIdsByUser_Username(username);

        if (userStoreIdStrs != null && !userStoreIdStrs.isEmpty()) {
            List<Long> storeIdLongs = userStoreIdStrs.stream()
                    .filter(id -> id != null && id.matches("\\d+"))
                    .map(Long::valueOf)
                    .distinct()
                    .collect(java.util.stream.Collectors.toList());

            if (!storeIdLongs.isEmpty()) {
                List<OfflineStore> stores = offlineStoreRepository.findByStoreIdIn(storeIdLongs);
                for (OfflineStore store : stores) {
                    String sId = String.valueOf(store.getStoreId());
                    storeMap.put(sId, store.getName());
                    storeOptions.add(Map.of("storeId", sId, "name", store.getName()));
                }
            }
        }
        model.addAttribute("storeMap", storeMap);
        model.addAttribute("storeOptions", storeOptions);

        // 4. 【核心修改】計算符合「當前篩選條件」且狀態為 COMPLETED 的總金額
        java.math.BigDecimal filteredTotalRevenue = sellApplicationRepository.sumCompletedFinalPriceByFilters(
                username,
                SellApplication.TransactionMode.BUYOUT,
                storeId,
                completedAtStartDt,
                completedAtEndDt,
                finalPriceMode,
                finalPriceVal1,
                finalPriceVal2
        );

        // 保留原有的全局已結算數量統計 (可選)
        long settledCount = sellApplicationRepository.findByUserAndStatus(user, SellApplication.ApplicationStatus.COMPLETED).size();

        // 5. 將數據放入 Model
        model.addAttribute("applications", applications);
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", applications.getTotalPages());
        model.addAttribute("filteredTotalRevenue", filteredTotalRevenue); // 👈 傳遞符合條件的總金額

        // 【新增】計算全局累計總成交額（所有 COMPLETED 狀態，不受篩選影響）
        java.math.BigDecimal totalRevenue = sellApplicationRepository.sumCompletedFinalPriceByUserAndStatus(
                username,
                SellApplication.TransactionMode.BUYOUT
        );
        model.addAttribute("totalRevenue", totalRevenue); // 👈 傳遞全局總金額

        model.addAttribute("settledCount", settledCount);
        model.addAttribute("totalElements", applications.getTotalElements());
        model.addAttribute("smartPages", org.example.website.util.PaginationUtils.generateSmartPagination(page - 1, applications.getTotalPages()));

        return "my-sell-applications";
    }

    /**
     * API: 獲取出售申請詳情（AJAX 調用）
     */
    @Operation(
            summary = "獲取出售申請詳情",
            description = "根據申請 ID 獲取出售申請的詳細資訊，包含圖片路徑與狀態。僅限申請人本人查看。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "獲取成功", content = @Content(schema = @Schema(implementation = Result.class))),
            @ApiResponse(responseCode = "403", description = "無權訪問該申請"),
            @ApiResponse(responseCode = "404", description = "申請不存在")
    })
    @GetMapping("/api/{id}")
    @ResponseBody
    public ResponseEntity<?> getApplicationDetail(
            @Parameter(description = "出售申請的唯一 ID", example = "1", required = true)
            @PathVariable Long id,
            Authentication authentication) {

        try {
            SellApplication application = sellApplicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("申請不存在"));

            // 權限檢查：只能查看自己的申請
            if (!application.getUser().getUsername().equals(authentication.getName())) {
                return ResponseEntity.status(403).body(Result.error("無權訪問"));
            }

            return ResponseEntity.ok(Result.okWithData("成功", application));

        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Result.error(e.getMessage()));
        }
    }

    /**
     * POST: 取消出售申請
     */
    @Operation(
            summary = "取消出售申請",
            description = "將狀態為 PENDING (待處理) 的出售申請更改為 CANCELLED (已取消)。僅限申請人本人操作，不物理刪除數據。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "申請已取消", content = @Content(schema = @Schema(implementation = Result.class))),
            @ApiResponse(responseCode = "400", description = "申請已在處理中，無法取消"),
            @ApiResponse(responseCode = "403", description = "無權操作"),
            @ApiResponse(responseCode = "404", description = "申請不存在")
    })
    @PostMapping("/cancel/{id}")
    @ResponseBody
    public ResponseEntity<Result> cancelApplication(
            @Parameter(description = "要取消的出售申請 ID", example = "1", required = true)
            @PathVariable Long id,
            Authentication authentication) {
        try {
            SellApplication application = sellApplicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("申請不存在"));

            // 權限檢查：只能取消自己的申請
            if (!application.getUser().getUsername().equals(authentication.getName())) {
                return ResponseEntity.status(403).body(Result.error("無權操作"));
            }

            // 只有 PENDING 狀態可以取消
            if (application.getStatus() != SellApplication.ApplicationStatus.PENDING) {
                return ResponseEntity.badRequest().body(Result.error("該申請已在處理中，無法取消"));
            }

            // 將狀態改為 CANCELLED (不直接刪除數據，保留記錄)
            application.setStatus(SellApplication.ApplicationStatus.CANCELLED);
            sellApplicationRepository.save(application);

            return ResponseEntity.ok(Result.ok("申請已取消"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Result.error("系統錯誤：" + e.getMessage()));
        }
    }

    /**
     * POST: 徹底刪除出售申請記錄（物理刪除，非取消）
     */
    @Operation(
            summary = "徹底刪除出售申請記錄",
            description = "物理刪除出售申請的數據庫記錄。僅限申請人本人操作，此操作不可逆，請謹慎使用。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "申請記錄已徹底刪除", content = @Content(schema = @Schema(implementation = Result.class))),
            @ApiResponse(responseCode = "403", description = "無權操作"),
            @ApiResponse(responseCode = "404", description = "申請不存在")
    })
    @PostMapping("/delete/{id}")
    @ResponseBody
    public ResponseEntity<Result> deleteApplication(
            @Parameter(description = "要刪除的出售申請 ID", example = "1", required = true)
            @PathVariable Long id,
            Authentication authentication) {
        try {
            SellApplication application = sellApplicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("申請不存在"));

            // 權限檢查：只能刪除自己的申請
            if (!application.getUser().getUsername().equals(authentication.getName())) {
                return ResponseEntity.status(403).body(Result.error("無權操作"));
            }

            // 徹底刪除數據庫記錄
            sellApplicationRepository.deleteById(id);

            return ResponseEntity.ok(Result.ok("申請記錄已徹底刪除"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Result.error("系統錯誤：" + e.getMessage()));
        }
    }

    // ==========================================
    //  渲染編輯頁面 (加載現有數據)
    // ==========================================
    @Hidden
    @GetMapping("/edit/{id}")
    public String editApplication(@PathVariable Long id, Model model, Authentication authentication) {
        // 1. 查找申請記錄
        SellApplication app = sellApplicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("申請不存在"));

        // 2. 權限校驗
        if (!app.getUser().getUsername().equals(authentication.getName())) {
            return "redirect:/sell/my-applications";
        }

        // 3. 狀態校驗
        if (app.getStatus() != SellApplication.ApplicationStatus.PENDING) {
            return "redirect:/sell/my-applications";
        }

        // 4. 設置編輯模式標誌
        model.addAttribute("isEditMode", true);
        // 【修正】属性名从 "application" 改为 "sellApp"。
// 【原因】application 是 Thymeleaf Web 上下文保留字（param / session / application 三者之一，
//         映射 ServletContext 属性），Model 中使用该键名会被内置对象遮蔽，
//         前端 ${application.xxx} 实际取到的是 ServletContext 包装对象而非 SellApplication 实体。
// 【症状】不改则编辑页所有依赖 application 的 th:value / th:selected / JS 内联全部解析失败，
//         表现为文本框与下拉框无回填（而 accessoriesList、imagePathsMap 因独立命名不受影响）。
        model.addAttribute("sellApp", app);

        // 5. 解析附件 JSON 為 List
        List<String> accessoriesList = new ArrayList<>();
        if (app.getAccessories() != null) {
            try {
                accessoriesList = objectMapper.readValue(app.getAccessories(),
                        new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            } catch (Exception e) {
                // 忽略解析錯誤
            }
        }
        model.addAttribute("accessoriesList", accessoriesList);

        // 6. 解析圖片路徑 JSON 為 Map
        Map<String, String> imagePathsMap = new HashMap<>();
        if (app.getImagePaths() != null) {
            try {
                imagePathsMap = objectMapper.readValue(app.getImagePaths(),
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
            } catch (Exception e) {
                // 忽略解析錯誤
            }
        }
        model.addAttribute("imagePathsMap", imagePathsMap);

        // ==========================================
        // 【新增】數據格式轉換，確保前端能正確匹配
        // ==========================================

        // 轉換品牌為小寫（匹配 HTML 選項值）
        String brandForSelect = app.getBrand() != null ? app.getBrand().toLowerCase() : "";
        model.addAttribute("brandForSelect", brandForSelect);

        // 轉換成色為小寫（匹配 HTML 選項值）
        String conditionForSelect = app.getCondition() != null ? app.getCondition().toLowerCase() : "";
        model.addAttribute("conditionForSelect", conditionForSelect);

        // 轉換功能狀況為小寫（匹配 HTML 選項值）
        String functionStatusForSelect = app.getFunctionStatus() != null ?
                app.getFunctionStatus().toLowerCase().replace(" ", "_") : "";
        model.addAttribute("functionStatusForSelect", functionStatusForSelect);

        // ==========================================

        return "sell";
    }

    // ==========================================
    //  處理更新請求 (PUT)
    // ==========================================
    @PutMapping("/update/{id}")
    @ResponseBody
    public ResponseEntity<Result> updateApplication(
            @PathVariable Long id,
            @ModelAttribute @Valid SellApplicationDTO dto,
            Authentication authentication) {
        try {
            // 1. 查找申請記錄
            SellApplication app = sellApplicationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("申請不存在"));

            // 2. 權限校驗
            if (!app.getUser().getUsername().equals(authentication.getName())) {
                return ResponseEntity.status(403).body(Result.error("無權操作"));
            }

            // 3. 狀態校驗
            if (app.getStatus() != SellApplication.ApplicationStatus.PENDING) {
                return ResponseEntity.badRequest().body(Result.error("該申請已在處理中，無法修改"));
            }

            // 4. 更新基礎文本字段
            app.setBrand(dto.getBrand());
            app.setSeries(dto.getSeries());
            app.setModel(dto.getModel());
            app.setPurchaseYear(dto.getPurchaseYear());
            app.setQuantity(dto.getQuantity() != null ? dto.getQuantity() : 1);
            app.setCondition(dto.getCondition());
            app.setFunctionStatus(dto.getFunctionStatus());
            app.setNotes(dto.getNotes());

            // 5. 更新附件 (如果前端有傳)
            if (dto.getAccessories() != null) {
                app.setAccessories(objectMapper.writeValueAsString(dto.getAccessories()));
            }

            // 6. 更新預約資訊
            app.setStoreId(dto.getStoreId());
            app.setAppointmentDate(dto.getAppointmentDate());
            app.setAppointmentTimeSlot(dto.getAppointmentTimeSlot());

            // 7. 處理圖片更新 (僅當用戶上傳了新圖片時才覆蓋)
            Map<String, MultipartFile> imageFiles = new HashMap<>();
            if (dto.getImgDial() != null && !dto.getImgDial().isEmpty()) imageFiles.put("dial", dto.getImgDial());
            if (dto.getImgCaseback() != null && !dto.getImgCaseback().isEmpty()) imageFiles.put("caseback", dto.getImgCaseback());
            if (dto.getImgCard() != null && !dto.getImgCard().isEmpty()) imageFiles.put("card", dto.getImgCard());
            if (dto.getImgFlaws() != null && !dto.getImgFlaws().isEmpty()) imageFiles.put("flaws", dto.getImgFlaws());
            if (dto.getImgExtra() != null && !dto.getImgExtra().isEmpty()) imageFiles.put("extra", dto.getImgExtra());

            if (!imageFiles.isEmpty()) {
                // 解析舊路徑
                Map<String, String> oldPaths = new HashMap<>();
                if (app.getImagePaths() != null) {
                    oldPaths = objectMapper.readValue(app.getImagePaths(), new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
                }

                // 上傳新圖片
                String tempId = System.currentTimeMillis() + "_" + authentication.getName();
                Map<String, String> newPaths = fileStorageService.uploadMultipleImages(imageFiles, tempId);

                // 新圖片覆蓋舊圖片路徑 (保留未上傳的舊圖片路徑)
                oldPaths.putAll(newPaths);
                app.setImagePaths(objectMapper.writeValueAsString(oldPaths));
            }

            // 8. 保存到數據庫
            sellApplicationRepository.save(app);

            return ResponseEntity.ok(Result.ok("申請資料更新成功"));

        } catch (IOException e) {
            return ResponseEntity.badRequest().body(Result.error("文件處理失敗：" + e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Result.error("系統錯誤，請稍後重試"));
        }
    }

    /**
     * 渲染查看頁面 (唯讀模式)
     */
    @Hidden
    @GetMapping("/view/{id}")
    public String viewApplication(@PathVariable Long id, Model model, Authentication authentication) {
        // 1. 查找申請記錄
        SellApplication app = sellApplicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("申請不存在"));

        // 2. 權限校驗
        if (!app.getUser().getUsername().equals(authentication.getName())) {
            return "redirect:/sell/my-applications";
        }

        // 3. 設置查看模式標誌 (關鍵)
        model.addAttribute("isViewMode", true);
        model.addAttribute("sellApp", app);

        // 4. 解析附件 JSON 為 List
        List<String> accessoriesList = new ArrayList<>();
        if (app.getAccessories() != null) {
            try {
                accessoriesList = objectMapper.readValue(app.getAccessories(),
                        new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            } catch (Exception e) {
                // 忽略解析錯誤
            }
        }
        model.addAttribute("accessoriesList", accessoriesList);

        // 5. 解析圖片路徑 JSON 為 Map
        Map<String, String> imagePathsMap = new HashMap<>();
        if (app.getImagePaths() != null) {
            try {
                imagePathsMap = objectMapper.readValue(app.getImagePaths(),
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
            } catch (Exception e) {
                // 忽略解析錯誤
            }
        }
        model.addAttribute("imagePathsMap", imagePathsMap);

        // 6. 數據格式轉換，確保前端能正確匹配
        String brandForSelect = app.getBrand() != null ? app.getBrand().toLowerCase() : "";
        model.addAttribute("brandForSelect", brandForSelect);

        String conditionForSelect = app.getCondition() != null ? app.getCondition().toLowerCase() : "";
        model.addAttribute("conditionForSelect", conditionForSelect);

        String functionStatusForSelect = app.getFunctionStatus() != null ?
                app.getFunctionStatus().toLowerCase().replace(" ", "_") : "";
        model.addAttribute("functionStatusForSelect", functionStatusForSelect);

        return "sell"; // 復用 sell.html 模板
    }
}