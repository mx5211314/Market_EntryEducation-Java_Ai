package com.investedu.smartassistant.agent;

import com.investedu.smartassistant.entity.RiskAssessment;
import lombok.Data;

import java.util.List;
import java.util.Map;

/** 一次引导请求的结果，测评复用数据库实体。 */
@Data
public class GraphState {
    private String intent;
    private String finalAnswer;
    private RiskAssessment riskAssessment;
    private String riskLevelCode;
    private List<Map<String, Object>> sources = List.of();
    private String error;
}
