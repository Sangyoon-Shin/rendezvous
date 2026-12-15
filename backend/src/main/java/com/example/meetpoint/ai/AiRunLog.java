package com.example.meetpoint.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AI 실행 기록 (specs/004-spring-ai plan R5). 사용자 입력 원문은 남기지 않고(헌법 III),
 * 실행 종류 · 호출한 Tool 이름 · 모델 호출 수 · 중복 Tool 호출 수 · 소요 시간 · 성공 여부만 한 줄로 남긴다.
 * 발표용 "Tool 호출" 증빙과 평가 세트(tools/ai-eval)의 측정에 쓴다.
 *
 * <p>Tool 과 Tool 왕복은 ChatClient 호출과 같은 스레드에서 실행되므로, 호출 하나의 기록을 스레드 단위로 모은다.
 */
public final class AiRunLog {

    /**
     * 호출 하나의 기록.
     *
     * @param tools      불린 Tool 이름 (순서대로)
     * @param modelCalls 모델 호출 수 = Tool 왕복 수 + 1 (마지막 답)
     * @param duplicates 같은 Tool 을 같은 값으로 다시 부른 수
     */
    public record Run(List<String> tools, int modelCalls, int duplicates) {

        static final Run EMPTY = new Run(List.of(), 0, 0);
    }

    private static final class State {
        final List<String> tools = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        int rounds;
        int duplicates;

        synchronized Run run() {
            return new Run(List.copyOf(tools), rounds + 1, duplicates);
        }
    }

    /** 다른 스레드(시간 초과를 판단하는 쪽)에서 진행 상황을 읽기 위한 손잡이. */
    public static final class Handle {
        private final State state;

        private Handle(State state) {
            this.state = state;
        }

        /** 지금까지의 기록 (모델 답을 기다리는 중이면 그 호출도 셈에 넣는다). */
        public Run snapshot() {
            return state.run();
        }
    }

    private static final Logger log = LoggerFactory.getLogger("ai");
    private static final ThreadLocal<State> STATE = new ThreadLocal<>();

    private AiRunLog() {
    }

    /** AI 호출 시작: 이 스레드의 기록을 비운다. */
    static Handle begin() {
        State s = new State();
        STATE.set(s);
        return new Handle(s);
    }

    /** Tool 이 불렸음을 적는다 (Tool 메서드 안에서). */
    static void tool(String name) {
        tool(name, "");
    }

    /**
     * Tool 이 불렸음을 적는다. key 는 중복 판단용 인자 값이며 기록에는 남기지 않는다.
     *
     * @return 이번 호출에서 같은 Tool 을 같은 값으로 이미 불렀으면 true
     */
    static boolean tool(String name, String key) {
        State s = STATE.get();
        if (s == null) {
            return false;
        }
        synchronized (s) {
            s.tools.add(name);
            boolean dup = !s.seen.add(name + "\u0000" + key);
            if (dup) {
                s.duplicates++;
            }
            return dup;
        }
    }

    /** 모델이 Tool 을 불러 한 번 더 왕복했음을 적는다 ({@link ToolRoundCounter}). */
    static void round() {
        State s = STATE.get();
        if (s != null) {
            synchronized (s) {
                s.rounds++;
            }
        }
    }

    /** AI 호출 끝: 이 스레드의 기록을 돌려주고 비운다. */
    static Run end() {
        State s = STATE.get();
        STATE.remove();
        return s == null ? Run.EMPTY : s.run();
    }

    /**
     * 실패 원인 확인용 짧은 메시지 (API 오류 코드 · 설명). 입력 원문은 오류 메시지에 들어가지 않지만,
     * 혹시 모를 노출을 줄이려고 200자로 자르고 따옴표 안 내용은 가린다.
     */
    static String safeMessage(Throwable e) {
        String m = String.valueOf(e.getMessage()).replaceAll("\"[^\"]{40,}\"", "\"…\"");
        return m.length() > 200 ? m.substring(0, 200) + "…" : m;
    }

    static void record(String kind, Run run, long millis, String outcome) {
        log.info("ai run kind={} tools={} calls={} dup={} ms={} outcome={}", kind, run.tools(), run.modelCalls(),
                run.duplicates(), millis, outcome);
    }
}
