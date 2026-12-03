# 📖 項目簡介 (Project Overview)

**ChronoTeam** 是一個專為高端二奢名錶市場量身打造的**全鏈路交易、鑑定履約與社區生態平台**。系統不僅涵蓋了標準的 B2C 電商購物閉環，更深度結合了二手名錶行業特有的 **「C2B 出售申請 -> 專業鑑定審計 -> 門店履約 -> 財務平帳」** 核心業務流。

平台採用 **React 18 (Hooks) + Thymeleaf** 的混合渲染架構，兼顧了 SEO 首屏性能與高互動組件（如富文本評論區、實時購物車、互動中心）的極致體驗。後端基於 **Spring Boot 3** 構建，引入了 **Redis 分佈式限流**、**SSE 實時消息推送**、**Jsoup 嚴格 XSS 防禦**、**細粒度動態 RBAC 權限**以及**多維度財務報表快照機制**，確保在高併發交易與嚴格的社區風控下，數據的絕對一致性、可審計性與安全性。

### 🌟 核心業務亮點
1.  **多角色協同與精細化門店履約**：系統內置 7 大角色（Admin, Customer, Sales, Courier, Appraiser, Online_Staff, Store_Manager），支援門店「統一/每日獨立」營業時間、暫停營業及退貨預約配置；結帳與售後系統嚴格校驗門店狀態，並支援快遞員訂單認領與調度。
2.  **C2B 出售鑑定與全鏈路售後閉環**：首創完整的「出售申請」流程，支援代客下單、鑑定師指派、圖片 JSON 化管理與**字段級審計日誌 (AuditLog)**；售後系統支援退貨/換貨差價計算，換貨時自動生成新線下訂單並觸發財務平帳。
3.  **矩陣式公告觸達與 SSE 實時互動**：引入 `Announcement` 一對多架構，支援富文本編輯與精準定向推送（全體/指定角色/指定門店/指定用戶/指定商品訂閱者）；結合 SSE 實現「互動中心」（回覆/@/點讚）未讀消息的毫秒級實時推送與橫幅提示。
4.  **全維度庫存調撥與財務審計矩陣**：支援線上總倉與線下門店的原子調撥（UUID 批次號關聯出入庫日誌）；首創「單價快照」機制的季度財務報表，精準記錄 GMV、純退貨退款、換貨抵扣、門店收購成本，確保財務數據可溯源、防篡改。
5.  **動態風控與細粒度 RBAC 權限**：基於 Redis ZSet 滑動窗口的雙重保險限流機制；後台支援透過 `SystemConfig` 動態配置「售後訂單鎖定規則」與「最高覆蓋/鑑定授權角色」，實現無需改碼的靈活權限管控。

---

# 🛠️ 技術棧 (Tech Stack)

## 🖥️ 後端 (Backend)
*   **核心框架**：Java 17+, Spring Boot 3.x, Spring MVC, Spring Data JPA
*   **安全與認證**：
    *   **Spring Security**：自定義 `CustomUserDetails` 將用戶 ID 與 Role 存入 Session，實現**零查庫開銷**的 O(1) 權限校驗。
    *   **XSS 防禦**：引入 **Jsoup** 配置嚴格的 HTML 白名單（Safelist），在評論/回覆提交時自動清洗惡意腳本，同時保留富文本格式。
*   **數據持久化與查詢優化**：
    *   **JPA Specification**：熟練運用 `Specification` 實現後台複雜的多條件動態組合查詢（如訂單、出售申請篩選）。
    *   **樂觀鎖與原子操作**：在庫存扣減、收藏數/訂閱數增減時，使用 JPQL `UPDATE ... SET count = count + 1` 或 `CASE WHEN` 防止併發超賣與數據覆蓋。
    *   **Native SQL 特殊場景**：恢復被刪除評論時，使用原生 `INSERT` 強制復用原始 `review_id`，確保前端歷史跳轉鏈接與互動數據的完整性。
*   **緩存與分佈式中間件**：**Redis**
    *   使用 **ZSet (Sorted Set)** 實現滑動窗口限流算法。
    *   配置 `GenericJackson2JsonRedisSerializer` 解決 `LocalDateTime` 序列化與多態類型還原問題。
    *   分佈式封禁標記（Redis + DB 雙重保險，防止 Redis 丟失導致封禁失效）。
*   **實時通訊**：**Spring SseEmitter** (Server-Sent Events)，實現單向實時消息推送（未讀通知、互動提醒）。
*   **API 文檔**：Swagger / OpenAPI 3 (`springdoc-openapi`)，全量接口配備詳細的 `@Operation` 與 `@ApiResponse` 註解。
*   **定時任務**：Spring Scheduling (`@Scheduled`)，用於每日財務報表初始化、過期封禁狀態懶檢查與自動解封、瀏覽歷史定期清理。

## 🎨 前端 (Frontend)
*   **混合渲染架構**：
    *   **Thymeleaf (SSR)**：負責頁面骨架、SEO 友好型頁面及後台管理系統的 Fragment 組件化復用。
    *   **React 18 (Hooks)**：負責高互動模塊（如：評論區 `ReviewsContainer`、購物車下拉 `CartDropdown`、收藏按鈕 `FavoriteButton`）。
*   **狀態管理**：**Zustand** (輕量級狀態庫，管理購物車選中狀態、彈窗開關，避免 Context 過度渲染)。
*   **JS 模塊化設計**：採用命名空間模式（如 `window.Cart`, `window.Auth`, `window.ChronoTeamOrders`）封裝全局邏輯，避免變量污染，並提供 Bridge Layer 兼容 Thymeleaf 的 `onclick` 內聯調用。
*   **UI 與視覺特效**：
    *   **CSS Variables** 驅動的全局主題切換（Day/Night/Qixi）。
    *   **自研 CSS 動畫**：星空閃爍 (`starsTwinkle`)、霓虹流光 (`nightGlow`)、心跳脈衝 (`iconPulse`)、平滑過渡與彈性緩動 (`cubic-bezier`)。
*   **圖表與編輯器**：**ECharts** (後台數據儀表板)、**Quill.js** (後台公告富文本)、基於 `contentEditable` 自研輕量級評論區富文本工具欄（**核心修復了 IME 輸入法組合時的 React 狀態重渲染導致光標錯亂問題**）。

---

# 🚀 核心業務模塊深度解析 (Key Business Modules)

### 1. 💰 全鏈路財務審計與庫存調撥系統
*   **多倉庫原子調撥**：支援「線上總倉 ↔ 線下門店」及「門店 ↔ 門店」的庫存調撥。每次調撥生成唯一的 `transferBatchId` (UUID)，並同時寫入出入庫兩條 `InventoryAdjustmentLog`，確保賬實相符。
*   **財務報表快照矩陣**：
    *   **每日/門店報表**：實時累加線上/線下 GMV、訂單數、退貨退款金額、門店收購成本。
    *   **季度銷售報表**：採用 **「年份+季度+商品ID+單價+渠道+門店」唯一約束**。若同一商品單價發生變更，系統不會合併數據，而是生成新的快照記錄，確保歷史財務數據的絕對精確。
*   **售後財務平帳**：當售後申請（退貨/換貨）狀態變更為 COMPLETED 時，系統自動觸發財務扣減邏輯，精確計算差價並同步更新對應日期的 Daily/Store 報表；**換貨場景下，系統會自動生成一筆新的線下購物訂單來代表顧客的「補差價/購買」行為**，完美閉環。

### 2. 🏪 多門店履約與動態配送計算
*   **門店複雜配置**：門店支援「統一營業時間」或「每日獨立營業時間」（JSON 格式存儲），並支援設置「暫停營業日期範圍」與「固定休息日」。
*   **智能截單與日期計算**：結帳頁面根據後台配置的配送模式（`NEXT_DAY` / `SPECIFIC_DAYS` / `CUSTOM`）與全局截單時間，結合當前時間，**動態計算並過濾出未來可用的送貨/取貨日期**，自動標記已過期或超出營業時間的選項。
*   **快遞員調度閉環**：後台支援管理員分配快遞員或快遞員自主認領訂單，支援狀態流轉（已付款 -> 已發貨 -> 已完成）及取消認領邏輯。

### 3. ♻️ C2B 出售鑑定與全維度售後閉環
*   **出售申請與審計**：支援用戶發佈出售申請（多圖上傳、附件勾選），管理員可「代客下單」。核心引入 **`SellApplicationAuditLog`**，記錄所有字段變更（如鑑定師指派、價格修改、狀態流轉）及修改原因，滿足高端二奢行業的嚴格審計需求。
*   **售後預約與校驗**：用戶申請退貨/換貨時，系統嚴格校驗所選門店的營業時間、是否處於暫停營業期、是否為固定休息日，並動態限制可選時間段。
*   **換貨差價計算**：後台審核換貨時，支援選擇新商品，系統自動計算「新商品總價 - 舊商品退款」的差價，並記錄顧客實際支付金額與找零/餘額。

### 4. 📢 矩陣式公告觸達與 SSE 實時互動
*   **精準定向公告**：`Announcement` 系統支援富文本，可精準發送給「全體用戶 / 全體員工 / 指定角色 / 指定門店及角色 / 指定單個用戶 / 指定商品訂閱者」，並透過 `AnnouncementReceipt` 追蹤已讀/未讀狀態。
*   **互動中心與 SSE**：將評論互動細分為「我的評論 / 回覆我的 / @我的 / 我的點讚 / 點讚我的」。後端透過 `NotificationPushService` 毫秒級推送未讀計數變化，前端導航欄紅點閃爍，並在當前 Tab 頁彈出「收到新互動」橫幅提示。

### 5. 🛡️ 社區風控與動態 RBAC 權限
*   **滑動窗口限流**：`RateLimitService` 使用 Redis ZSet 記錄用戶操作時間戳，實現「1分鐘內單條評論最多10次操作」、「全局最多20次操作」的精準限流，觸發閾值自動封禁。
*   **動態權限配置**：透過 `SystemConfig` 動態配置「售後訂單店員接收後是否鎖定」、「擁有最高覆蓋權限的角色列表」、「允許執行鑑定操作的角色列表」，實現無需重啟/改碼的靈活權限管控。
*   **處罰與申訴閉環**：管理員可執行「有期禁言」或「永久拉黑」，用戶可透過站內信發起申訴（支援多次申訴限制），管理員審核後自動觸發狀態流轉與通知。

---

## 🛠️ 管理員後台功能矩陣
*   **數據儀表板 (Dashboard)**：核心指標（今日總營收、毛利潤、新增出售申請、訂單量、待鑑定、退貨/退款額、收購支出、新增用戶），門店收入明細，ECharts 圖表（營收對比、出售申請趨勢）。
*   **核心業務管理**：採購管理（供應商自動完成、入庫日誌）、商品管理（網購/門店庫存 Tab 切換、首頁推薦權重智能排序）、訂單管理（全字段視圖、複雜篩選、取消過期訂單、提醒取貨）、售後申請管理（退貨/換貨審核、入庫操作）、用戶管理（7大角色、門店歸屬）、評論審核（關鍵詞管理、歸檔恢復）。
*   **名錶平台特色**：出售申請管理（代客下單、鑑定指派、審計日誌查看、財務結算）。
*   **系統與權限**：處罰與申訴管理、網站外觀設置（Day/Night/Qixi 主題）、線下店鋪管理（複雜營業時間與退貨規則配置）、系統公告管理、系統配置（物流、退換貨、通知跑馬燈、員工權限）。

---

## 🏗️ 核心架構與技術深度解析 (Technical Highlights)

1.  **高併發防超賣設計 (Optimistic Locking)**  
    線下門店庫存扣減採用 JPQL 原子更新語句：`UPDATE StoreInventory ... WHERE quantity >= :deductQty`。利用數據庫行鎖與條件判斷，徹底杜絕高併發下的超賣問題，無需引入重量級分佈式鎖。
2.  **Redis ZSet 滑動窗口限流**  
    評論點贊/踩等高频操作，使用 Redis `ZSet` 記錄毫秒級時間戳。通過 `removeRangeByScore` 清理過期數據並統計窗口內操作次數。觸發閾值後自動寫入封禁記錄並設置 Redis 過期鍵。**雙重保險**：即使 Redis 數據丟失，Service 層也會通過 DB 查詢 `bannedUntil` 進行兜底校驗。
3.  **JPA 極致性能優化**  
    *   **解決 N+1 查詢**：後台訂單/用戶列表使用 `LEFT JOIN FETCH` 或批量 `IN` 查詢一次性加載關聯實體。
    *   **高效聚合統計**：未讀消息數量統計直接使用 `COUNT(r)` 的 JPQL 查詢，避免將大量數據加載到內存中過濾。
    *   **Specification 動態查詢**：後台複雜篩選（如訂單、出售申請）使用 `Specification` 動態拼接 SQL，避免寫死大量 `if-else` 查詢方法。
4.  **零查庫鑒權設計 (Zero-DB-Query Auth)**  
    自定義 `CustomUserDetails` 在用戶登入時，一次性將 `User` 的 `ID` 和 `Role` 枚舉載入 SecurityContext。後續所有接口（如 `SecurityUtils.isAdmin()`）直接從內存中讀取 Role 進行 O(1) 校驗，徹底消除權限驗證時的數據庫開銷。
5.  **懶加載狀態自愈 (Lazy Self-Healing)**  
    針對用戶封禁狀態的檢查 (`isUserBanned`)，採用「查詢時順便修正過期狀態」的懶加載模式。若發現記錄已過期，立即更新 DB 狀態為 `EXPIRED` 並返回 false，取代了高耗時且易出錯的全表掃描定時任務。
6.  **事務原子性與財務平帳**  
    訂單創建、庫存扣減、財務報表更新，以及**售後換貨（生成新訂單 + 舊訂單退款 + 門店/全局報表同步更新）** 等複雜業務，均嚴格使用 `@Transactional` 確保 ACID 特性，任何環節失敗均整體回滾，確保財務數據絕對一致。
7.  **漸進式前端架構 (Progressive Enhancement)**  
    利用 Thymeleaf 處理 SEO 友好的靜態頁面和權限渲染，同時針對評論區 (`ReviewsContainer`)、購物車 (`CartDropdown`) 等需要複雜狀態管理的模塊，使用 React 18 Hooks 進行組件化開發，並通過 `ReactDOM.createRoot` 精準掛載到預留 DOM 節點，完美平衡首屏加載速度與用戶交互體驗。

---

## 📂 項目目錄結構

```text
├── src/main/java/org/example/website
│   ├── config/         # 安全配置、Redis配置、定時任務、數據初始化
│   ├── controller/     # RESTful API 與 Thymeleaf 頁面路由
│   ├── dto/            # 數據傳輸對象 (RegisterRequest, ApiResponse 等)
│   ├── entity/         # JPA 實體 (User, Product, Order, Review, AdminPenalty 等)
│   ├── repository/     # Spring Data JPA 接口與自定義 JPQL/Native 查詢
│   ├── security/       # 自定義 UserDetails 實現
│   ├── service/        # 核心業務邏輯 (訂單、評論、處罰、速率限制等)
│   └── util/           # 工具類 (UID生成器、SecurityUtils、分頁工具)
├── src/main/resources
│   ├── static/css/     # 全局樣式、側邊欄、管理後台樣式
│   ├── static/js/      # 全局腳本 (common.js, admin.js 等)
│   ├── static/react-assets/ # React 編譯後的評論區/購物車組件
│   └── templates/      # Thymeleaf HTML 模板 (首頁、詳情、後台、個人中心等)
```

---

## 📜 開發與運行說明

1. **環境準備**：JDK 17+, MySQL 8.0+, Redis, Node.js (用於前端構建)
2. **數據庫初始化**：啟動項目後，`DataInitializer` 會自動檢查並創建超級管理員帳號及基礎站點設置。
3. **前端構建**：React 組件通過本地構建引入，與 Thymeleaf 無縫融合。
4. **管理員登入**：默認帳號 `admin`（系統初始化日誌中會打印初始密碼，請在首次登入後修改）。

---

## 📸 系統截圖

<img width="1918" height="988" alt="image" src="https://github.com/user-attachments/assets/9661f92d-9aba-4a78-9028-806ad1f8d341" />
<img width="1885" height="822" alt="image" src="https://github.com/user-attachments/assets/584517e4-b075-4255-a38b-e2545278c859" />
<img width="1761" height="857" alt="image" src="https://github.com/user-attachments/assets/1eca248e-b7d8-462d-8bd8-4fe4102b4260" />
<img width="1913" height="906" alt="image" src="https://github.com/user-attachments/assets/c88ea245-bf38-4999-9424-8c01fb03396a" />

--- 

> **💡 提示**：本 README 嚴格基於當前代碼庫實際實現的功能編寫，所有技術亮點均可在對應的 Service/Repository 層找到源碼支撐。

