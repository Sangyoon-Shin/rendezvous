package com.example.meetpoint.ai;

import java.util.List;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

/**
 * Spring AI 가 Tool 을 실행할 때마다(= 모델과 한 번 더 왕복할 때마다) {@link AiRunLog#round()} 를 센다.
 * 자동 구성된 ToolCallingManager 를 감싸기만 하고 동작은 바꾸지 않는다. 모델 호출 수가 곧 시간 · 크레딧이라
 * 개선 전후 비교의 기준이 된다 (tools/ai-eval).
 */
@Component
class ToolRoundCounter implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        return bean instanceof ToolCallingManager m && !(bean instanceof Counting) ? new Counting(m) : bean;
    }

    record Counting(ToolCallingManager delegate) implements ToolCallingManager {

        @Override
        public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions options) {
            return delegate.resolveToolDefinitions(options);
        }

        @Override
        public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse response) {
            AiRunLog.round();
            return delegate.executeToolCalls(prompt, response);
        }
    }
}
