package com.example.meetpoint.purpose;

import java.util.Optional;

/** 사전에 없는 직접 입력 목적의 보조 해석 (D-40). 답은 정해진 목록 안의 값만 쓴다. */
public interface PurposeLlm {

    /**
     * @param purpose 목적 코드 (Subpurpose 이름) 또는 null
     * @param theme   테마 코드 (사전에 있는 코드) 또는 null
     * @param keyword 가게 검색어 (검증 전) 또는 null
     */
    record Answer(String purpose, String theme, String keyword) {
    }

    boolean available();

    /** 실패·시간 초과·한도 초과면 빈 값 (호출자가 기본 목적으로 대체). */
    Optional<Answer> classify(String text);
}
