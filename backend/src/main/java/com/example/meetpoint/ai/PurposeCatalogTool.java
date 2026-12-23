package com.example.meetpoint.ai;

import com.example.meetpoint.purpose.CustomPurposeDictionary;
import com.example.meetpoint.purpose.Subpurpose;
import java.util.Arrays;
import java.util.List;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

/**
 * AI 가 고를 수 있는 모임 목적 · 테마 목록 Tool (specs/004-spring-ai US2, plan R2).
 * 목록을 지시문에 적어 두지 않고 Tool 로 확인하게 해, 목록이 바뀌어도 지시문을 고치지 않는다(헌법 V "짐작하지 않고 Tool 로").
 * W-7 "더 하고 싶은 말" Agent 도 같은 Tool 을 쓴다.
 */
@Component
public class PurposeCatalogTool {

    /**
     * @param code 답에 그대로 쓸 코드
     * @param when 어떤 말에 어울리는지 (D-108)
     */
    public record Option(String code, String label, String when) {
    }

    /**
     * @param base 이 테마를 고르면 쓰는 기본 목적 코드
     * @param when 어떤 말에 어울리는지 (D-108)
     */
    public record ThemeOption(String code, String label, String base, String when) {
    }

    /** @param note 같은 실행에서 다시 불렸을 때만 채운다 (반복 호출 끊기) */
    public record Catalog(List<Option> purposes, List<ThemeOption> themes, String note) {
    }

    static final String REPEATED = "이미 받은 목록과 같다. 이 도구를 다시 부르지 말고 이 목록으로 바로 답한다.";

    private final CustomPurposeDictionary dictionary;

    public PurposeCatalogTool(CustomPurposeDictionary dictionary) {
        this.dictionary = dictionary;
    }

    @Tool(name = "listPurposes", description = """
            랑데부가 추천할 수 있는 모임 목적과 업종 테마 목록을 돌려준다.
            답의 purpose 는 purposes 의 code 중 하나, theme 은 themes 의 code 중 하나여야 한다.
            when 은 그 목적이나 테마가 어떤 말에 어울리는지다.
            목적이나 테마를 고르기 전에 반드시 이 도구로 목록을 확인한다.
            목록은 바뀌지 않으므로 한 번만 부르고, 받은 목록에서 바로 고른다.""")
    public Catalog listPurposes() {
        // 같은 실행에서 다시 부르면 목록과 함께 그만 부르라는 말을 붙인다.
        // 중복을 세기만 했을 때 한 번은 12회 반복 → 20초 시간 초과가 났다 (2026-12-15 평가 세트 U05)
        boolean repeated = AiRunLog.tool("listPurposes", "");
        List<Option> purposes = Arrays.stream(Subpurpose.values())
                .map(p -> new Option(p.name(), p.label(), dictionary.purposeWhen(p))).toList();
        List<ThemeOption> themes = dictionary.themes().stream()
                .map(t -> new ThemeOption(t.code(), t.label(), t.base().name(), t.when())).toList();
        return new Catalog(purposes, themes, repeated ? REPEATED : null);
    }
}
