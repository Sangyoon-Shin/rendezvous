package com.example.meetpoint.ai;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AI 실행 기록 (specs/004-spring-ai plan R5). 사용자 입력 원문은 남기지 않고(헌법 III),
 * 실행 종류 · 호출한 Tool 이름 · 소요 시간 · 성공 여부만 한 줄로 남긴다. 발표용 "Tool 호출" 증빙에 쓴다.
 *
 * <p>Tool 은 ChatClient 호출과 같은 스레드에서 실행되므로, 호출 하나의 Tool 목록을 스레드 단위로 모은다.
 */
public final class AiRunLog {

    private static final Logger log = LoggerFactory.getLogger("ai");
    private static final ThreadLocal<List<String>> TOOLS = new ThreadLocal<>();

    private AiRunLog() {
    }

    /** AI 호출 시작: 이 스레드의 Tool 목록을 비운다. */
    static void begin() {
        TOOLS.set(new ArrayList<>());
    }

    /** Tool 이 불렸음을 적는다 (Tool 메서드 안에서). */
    static void tool(String name) {
        List<String> tools = TOOLS.get();
        if (tools != null) {
            tools.add(name);
        }
    }

    /** AI 호출 끝: 이 스레드에서 불린 Tool 목록을 돌려주고 비운다. */
    static List<String> end() {
        List<String> tools = TOOLS.get();
        TOOLS.remove();
        return tools == null ? List.of() : List.copyOf(tools);
    }

    /**
     * 실패 원인 확인용 짧은 메시지 (API 오류 코드 · 설명). 입력 원문은 오류 메시지에 들어가지 않지만,
     * 혹시 모를 노출을 줄이려고 200자로 자르고 따옴표 안 내용은 가린다.
     */
    static String safeMessage(Throwable e) {
        String m = String.valueOf(e.getMessage()).replaceAll("\"[^\"]{40,}\"", "\"…\"");
        return m.length() > 200 ? m.substring(0, 200) + "…" : m;
    }

    static void record(String kind, List<String> tools, long millis, String outcome) {
        log.info("ai run kind={} tools={} ms={} outcome={}", kind, tools, millis, outcome);
    }
}
