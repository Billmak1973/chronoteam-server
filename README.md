# 📖 ChronoTeam 項目實錄 (Project Overview)

**ChronoTeam** 是一個基於 **Spring Boot 3** 與 **React 18** 混合架構開發的二手名錶交易與管理平台。系統覆蓋了從 C2B 出售申請、專業鑑定、B2C 線上銷售到線下門店履約的全業務鏈條，並集成了社區互動、財務報表統計及後台權限管理功能。

項目採用 **Thymeleaf (SSR)** 負責頁面骨架渲染以保證 SEO 基礎性能，同時在評論區、購物車等高互動模塊嵌入 **React 18** 組件以提升用戶體驗。後端通過 JPA 進行數據持久化，利用 Redis 處理緩存與限流，並建立了較為完善的財務審計日誌與多維度報表體系。

### 🌟 核心業務功能
1.  **多角色協同與門店管理**：支持 Admin, Customer, Sales, Courier, Appraiser, Online_Staff, Store_Manager 等多種角色。門店支持配置統一或每日獨立營業時間、暫停營業日期及退貨預約規則，訂單配送與售後流程會嚴格校驗這些配置。
2.  **C2B 出售與鑑定流程**：用戶可提交手錶出售申請，管理員可指派鑑定師、修改報價並記錄操作日誌（AuditLog）。支持圖片上傳與狀態流轉（待處理 -> 鑑定中 -> 已報價 -> 已完成/拒絕）。
3.  **全鏈路售後與財務平帳**：支持退貨與換貨申請。換貨場景下，系統會計算差價並自動生成新的線下訂單以完成財務閉環。所有交易與售後操作均會同步更新每日及門店財務報表。
4.  **公告與消息通知**：後台可發布富文本公告，支持定向推送（全體、指定角色、指定門店、指定用戶或商品訂閱者）。結合 SSE (Server-Sent Events) 實現未讀消息的實時推送與前端紅點提示。
5.  **庫存調撥與財務報表**：支持線上總倉與線下門店間的庫存調撥，並生成調撥日誌。財務報表採用「單價快照」機制，按季度、商品、渠道及門店維度記錄 GMV、收購成本及退款數據，確保歷史數據可追溯。

---

# 🛠️ 技術棧 (Tech Stack)

## 🖥️ 後端 (Backend)
*   **核心框架**：Java 17, Spring Boot 3.x, Spring MVC, Spring Data JPA
*   **安全與認證**：
    *   **Spring Security**：自定義 `CustomUserDetails`，將用戶 ID 與 Role 存入 Session，減少後續權限校驗時的數據庫查詢。
    *   **XSS 防禦**：使用 **Jsoup** 對用戶提交的富文本內容（如評論、公告）進行白名單過濾。
*   **數據持久化**：
    *   **JPA Specification**：用於後台複雜條件（如訂單、出售申請）的動態組合查詢。
    *   **樂觀鎖與原子更新**：在庫存扣減、收藏數變更等場景使用 JPQL 原子操作防止併發問題。
    *   **Native SQL**：在特定場景（如恢復刪除評論）使用原生 SQL 以保留原始 ID。
*   **緩存與中間件**：**Redis**
    *   使用 **ZSet** 實現基於滑動窗口的接口限流。
    *   存儲分佈式封禁標記，並與數據庫形成雙重校驗机制。
    *   配置 JSON 序列化器以正確處理 `LocalDateTime` 類型。
*   **實時通訊**：**Spring SseEmitter**，用於向客戶端推送未讀通知與互動提醒。
*   **其他**：Swagger/OpenAPI 3 文檔，Spring Scheduling 定時任務（用於報表初始化、過期封禁清理等）。

## 🎨 前端 (Frontend)
*   **混合渲染**：
    *   **Thymeleaf**：負責大部分頁面的服務端渲染及 Fragment 組件復用。
    *   **React 18 (Hooks)**：用於構建評論區 (`ReviewsContainer`)、購物車下拉框 (`CartDropdown`) 等需要複雜狀態管理的組件。
*   **狀態管理**：**Zustand**，用於管理購物車選中項、彈窗狀態等全局 UI 狀態。
*   **JS 架構**：採用命名空間模式（如 `window.ChronoTeam`, `window.Cart`）組織全局 JavaScript 邏輯，避免變量污染，並提供橋接層兼容 Thymeleaf 模板中的內聯調用。
*   **UI 與交互**：
    *   使用 CSS Variables 實現白天/夜间/七夕主題切換。
    *   集成 **ECharts** 用於後台數據可視化，**Quill.js** 用於富文本編輯。
    *   自研評論區富文本工具欄，解決了 IME 輸入法與 React 狀態同步的光標問題。

---

# 🚀 核心業務模塊解析

### 1. 💰 財務審計與庫存系統
*   **庫存調撥**：線上總倉與線下門店間的調撥通過 UUID 批次號關聯出入庫日誌，確保賬實相符。
*   **財務報表**：
    *   **日報表**：實時累加線上/線下 GMV、訂單數、退款額及門店收購成本。
    *   **季度報表**：基於「年份+季度+商品ID+單價+渠道+門店」的唯一約束生成快照。若商品單價變動，則生成新記錄而非合併，以保證財務精度。
*   **售後平帳**：售後申請完成時，自動觸發財務數據更新。換貨時生成的新線下訂單會納入當期業績統計。

### 2. 🏪 門店履約與配送
*   **門店配置**：支持 JSON 格式存儲每日獨立營業時間，並可設置暫停營業範圍與固定休息日。
*   **智能配送計算**：結帳時根據後台配置的配送模式與截單時間，動態計算並過濾可用的送貨/取貨日期，自動排除非營業時間。
*   **快遞調度**：支持管理員分配或快遞員自主認領訂單，並跟踪訂單狀態流轉。

### 3. ♻️ C2B 出售與售後
*   **出售申請審計**：引入 `SellApplicationAuditLog`，記錄鑑定師指派、價格修改、狀態變更等操作詳情，滿足審計需求。
*   **售後預約校驗**：用戶申請退貨/換貨時，前端與後端雙重校驗門店營業時間、暫停營業狀態及休息日限制。
*   **換貨邏輯**：後台審核換貨時，支持選擇新商品並自動計算差價，記錄顧客需補繳或退還的金額。

### 4. 📢 公告與互動中心
*   **定向公告**：`Announcement` 實體支持多種目標受眾類型，並通過 `AnnouncementReceipt` 表追蹤用戶的已讀/未讀狀態。
*   **SSE 推送**：後端通過 `NotificationPushService` 發送 SSE 事件，前端接收後更新導航欄紅點及彈出提示橫幅。

### 5. 🛡️ 風控與權限
*   **限流機制**：`RateLimitService` 利用 Redis ZSet 記錄操作時間戳，實現分鐘級別的頻率限制。觸發閾值後自動寫入封禁記錄。
*   **動態權限**：通過 `SystemConfig` 動態配置哪些角色擁有鑑定權限或最高覆蓋權限，無需修改代碼即可調整權限策略。
*   **處罰與申訴**：支持有期禁言與永久拉黑，用戶可發起申訴，管理員審核後自動更新狀態並發送通知。

---

# 🏗️ 技術亮點與架構細節

1.  **併發控制**：線下庫存扣減使用 JPQL `UPDATE ... WHERE quantity >= :deductQty`，利用數據庫行鎖防止超賣，避免了重量級分佈式鎖的開銷。
2.  **限流算法**：使用 Redis ZSet 實現滑動窗口限流，定期清理過期數據並統計窗口內請求數。結合數據庫封禁狀態進行兜底校驗，提高系統魯棒性。
3.  **查詢優化**：
    *   使用 `LEFT JOIN FETCH` 或批量 `IN` 查詢解決 N+1 問題。
    *   未讀消息統計直接使用 `COUNT` 查詢，避免加載大量實體對象。
    *   後台篩選使用 `Specification` 動態構建查詢條件。
4.  **權限校驗優化**：登入時將用戶角色載入 SecurityContext，後續接口通過內存檢查角色，減少數據庫訪問次數。
5.  **事務一致性**：訂單創建、庫存扣減、報表更新及售後換貨等複雜業務均包裹在 `@Transactional` 中，確保數據原子性。
6.  **漸進式前端增強**：Thymeleaf 負責基礎內容渲染，React 負責高互動組件，兩者通過 DOM 節掛載無縫結合，平衡了首屏加載速度與交互體驗。

---

# 📂 項目目錄結構

```text
├── src/main/java/org/example/website
│   ├── config/         # 安全、Redis、定時任務配置
│   ├── controller/     # REST API 與頁面路由控制器
│   ├── dto/            # 數據傳輸對象
│   ├── entity/         # JPA 實體類 (User, Product, Order, Report 等)
│   ├── repository/     # JPA Repository 接口
│   ├── security/       # 自定義 UserDetails 實現
│   ├── service/        # 核心業務邏輯服務
│   └── util/           # 工具類
├── src/main/resources
│   ├── static/css/     # CSS 樣式文件
│   ├── static/js/      # 全局 JavaScript 腳本
│   ├── static/react-assets/ # React 編譯產物
│   └── templates/      # Thymeleaf HTML 模板
```

---

# 📜 運行說明

1.  **環境要求**：JDK 17+, MySQL 8.0+, Redis, Node.js (用於前端構建)。
2.  **數據庫初始化**：項目啟動時，`DataInitializer` 會自動檢查並創建超級管理員帳號及基礎配置。
3.  **前端構建**：React 組件需預先構建並放置於 `static/react-assets` 目錄。
4.  **默認帳號**：系統初始化後會打印默認管理員帳號密碼，建議首次登入後立即修改。
---

## 📸 系統截圖

<img width="1918" height="988" alt="image" src="https://github.com/user-attachments/assets/9661f92d-9aba-4a78-9028-806ad1f8d341" />
<img width="1885" height="822" alt="image" src="https://github.com/user-attachments/assets/584517e4-b075-4255-a38b-e2545278c859" />
<img width="1761" height="857" alt="image" src="https://github.com/user-attachments/assets/1eca248e-b7d8-462d-8bd8-4fe4102b4260" />
<img width="1913" height="906" alt="image" src="https://github.com/user-attachments/assets/c88ea245-bf38-4999-9424-8c01fb03396a" />
<img width="1491" height="2218" alt="image" src="https://github.com/user-attachments/assets/fa28cb4c-2af4-45c8-ac94-00ccaf24665f" />

--- 

> **💡 提示**：本 README 嚴格基於當前代碼庫實際實現的功能編寫，所有技術亮點均可在對應的 Service/Repository 層找到源碼支撐。

