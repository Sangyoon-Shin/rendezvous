package com.example.meetpoint.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청마다 requestId 를 만들어 MDC 와 응답 헤더(X-Request-Id)에 넣고, 요청 결과를 한 줄로 기록한다.
 *
 * <p>개인정보 보호(명세서 15.2): 쿼리 문자열과 요청 본문은 기록하지 않는다.
 * 출발 좌표가 쿼리나 본문에 들어올 수 있기 때문이다.
 * 경로의 공유 토큰은 {@link LogSanitizer} 로 가린다(명세서 15.1·18.1).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "requestId";
    public static final String HEADER = "X-Request-Id";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request.getHeader(HEADER));
        long start = System.nanoTime();
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            log.info("{} {} -> {} ({} ms)", request.getMethod(), LogSanitizer.maskPath(request.getRequestURI()),
                    response.getStatus(), elapsedMs);
            MDC.remove(MDC_KEY);
        }
    }

    /** 클라이언트가 보낸 ID 는 형식이 안전할 때만 쓰고, 아니면 새로 만든다 (로그 주입 방지). */
    private String resolveRequestId(String incoming) {
        if (incoming != null && SAFE_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }
}
