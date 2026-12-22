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

    // ================= 【新增】商品屬性篩選 =================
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

    // ================= 分析配置 =================
    private String metric;      // "amount" 或 "quantity"
    private String groupBy;     // "year", "year-quarter", "store", "brand", "category", "product"
    private String sortOrder;   // "asc" 或 "desc"
}