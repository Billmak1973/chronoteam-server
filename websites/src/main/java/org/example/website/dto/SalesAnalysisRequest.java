package org.example.website.dto;

import lombok.Data;
import java.util.List;

@Data
public class SalesAnalysisRequest {
    private String timeMode;
    private List<Integer> years;
    private List<Integer> quarters;

    private String storeMode;
    private List<String> storeIds;
    private String metric;
    private String groupBy;
    private String sortOrder;
}