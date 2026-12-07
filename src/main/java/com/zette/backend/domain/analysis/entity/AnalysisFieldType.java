package com.zette.backend.domain.analysis.entity;

/** 분석 결과 필드 6개. AI 응답의 필드 이름(snake_case)과 짝을 이룬다. */
public enum AnalysisFieldType {

    ELIGIBILITY_CONDITION("eligibility_conditions"),
    PERIOD("periods"),
    FINAL_DEADLINE("final_deadlines"),
    REQUIRED_DOCUMENT("required_documents"),
    APPLICATION_METHOD("application_methods"),
    REQUIRED_ACTION("required_actions");

    private final String aiFieldName;

    AnalysisFieldType(String aiFieldName) {
        this.aiFieldName = aiFieldName;
    }

    public String aiFieldName() {
        return aiFieldName;
    }
}
