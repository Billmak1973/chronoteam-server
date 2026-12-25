package org.example.website.dto;

import lombok.Data;
import java.util.List;

@Data
public class SalesAnalysisRequest {

    // ================= 時間維度 =================
    private String timeMode;
    private List<Integer> years;
    private List<Integer> quarters;

    // ================= 門店/渠道維度 =================
    private String storeMode;
    private List<String> storeIds;

    // ================= 商品屬性篩選 =================
    /**
     * 選中的品牌列表 (前端多選框傳入)
     * 若包含 "__ALL__" 或為空，則表示不限制品牌
     */
    private List<String> brands;

    /**
     * 選中的分類列表 (前端多選框傳入)
     * 若包含 "__ALL__" 或為空，則表示不限制分類
     */
    private List<String> categories;

    /**
     * 【新增】產品名稱列表 (前端多選框傳入)
     * 用於精確匹配 productName。
     * 注意：在 Controller 層會處理與 brand/category 的互斥邏輯。
     * 若包含 "__ALL__" 或為空，則表示不限制產品名稱。
     */
    private List<String> productNames;

    // ================= 分析配置 =================
    private String metric;      // "amount" 或 "quantity"
    private String groupBy;     // "year", "year-quarter", "store", "brand", "category", "product"
    private String sortOrder;   // "asc" 或 "desc"

    /**
     * 組合模式排序依據
     * 僅當 metric = "both" 時生效："amount"（默認）或 "quantity"
     */
    private String sortBasis;
}