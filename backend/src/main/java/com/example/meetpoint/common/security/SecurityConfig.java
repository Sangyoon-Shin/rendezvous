package com.example.meetpoint.common.security;

import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.logging.RequestLoggingFilter;
import com.example.meetpoint.common.response.ErrorResponse;
import com.example.meetpoint.member.KakaoOAuth2UserService;
import com.example.meetpoint.member.NoStoreAuthorizedClientRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * 로그인 · 세션 · CSRF 설정 (001-member, plan "보안 구현").
 *
 * <ul>
 *   <li>카카오 로그인: {@code /oauth2/authorization/kakao?redirect=/내부경로} 로 시작. state 생성 · 검증과 인가 코드 교환은
 *       Spring Security 가 하고, 카카오 토큰은 저장하지 않는다. 로그인 성공 시 세션 id 를 바꾼다(세션 고정 방지).</li>
 *   <li>세션 쿠키는 HttpOnly · SameSite=Lax (application.yml). CSRF 토큰은 XSRF-TOKEN 쿠키 → X-XSRF-TOKEN 헤더.
 *       세션 쿠키가 실린 변경 요청에만 요구한다 — 쿠키를 쓰지 않는 비회원 Bearer 토큰 요청은 다른 사이트가 위조할 수 없다.</li>
 *   <li>회원 전용 경로는 {@code /api/me/**}. 나머지는 기존처럼 열어 두고, 모임의 방장 · 본인 판단은 MeetingService 가 한다.</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, KakaoOAuth2UserService kakaoUsers,
                                            RateLimiter rateLimiter, ObjectMapper mapper) throws Exception {
        // 토큰을 매 요청 읽어 XSRF-TOKEN 쿠키가 항상 내려가게 하고, axios 가 보내는 원래 값(마스킹 안 된 값)을 받는다
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);

        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(csrfHandler)
                        .requireCsrfProtectionMatcher(sessionCookieOnUnsafeMethod()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/me/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> writeError(res, req, mapper, ErrorCode.LOGIN_REQUIRED,
                                ErrorCode.LOGIN_REQUIRED.defaultMessage()))
                        .accessDeniedHandler((req, res, ex) -> writeError(res, req, mapper, ErrorCode.FORBIDDEN,
                                "보안 확인 값이 맞지 않아요. 새로고침한 뒤 다시 시도해 주세요.")))
                .oauth2Login(o -> o
                        .loginPage("/")
                        .authorizedClientRepository(new NoStoreAuthorizedClientRepository())
                        .userInfoEndpoint(u -> u.userService(kakaoUsers))
                        .successHandler((req, res, auth) -> {
                            SecurityEvents.record(SecurityEvents.Event.LOGIN_SUCCESS, CurrentMember.idOf(auth));
                            res.sendRedirect(takeRedirect(req));
                        })
                        .failureHandler((req, res, ex) -> {
                            String code = ex instanceof OAuth2AuthenticationException o2
                                    ? o2.getError().getErrorCode() : "error";
                            boolean cancelled = "access_denied".equals(code);
                            SecurityEvents.record(cancelled ? SecurityEvents.Event.LOGIN_CANCELLED
                                    : SecurityEvents.Event.LOGIN_FAILURE, null, code + kakaoErrorCode(ex));
                            takeRedirect(req);
                            res.sendRedirect(cancelled ? "/?login=cancelled" : "/?login=failed");
                        }))
                .logout(l -> l
                        .logoutUrl("/api/auth/logout")
                        .addLogoutHandler((req, res, auth) -> {
                            if (auth != null) {
                                SecurityEvents.record(SecurityEvents.Event.LOGOUT, CurrentMember.idOf(auth));
                            }
                        })
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .addFilterBefore(new LoginStartFilter(rateLimiter, mapper), OAuth2AuthorizationRequestRedirectFilter.class);
        return http.build();
    }

    /** 세션 쿠키가 실린 변경 요청만 CSRF 토큰을 요구한다. */
    static RequestMatcher sessionCookieOnUnsafeMethod() {
        return req -> !SAFE_METHODS.contains(req.getMethod()) && req.getRequestedSessionId() != null;
    }

    private static final java.util.regex.Pattern KAKAO_ERROR =
            java.util.regex.Pattern.compile("(KOE\\d{3})|\"error\"\\s*:\\s*\"([a-z_]{1,40})\"");

    /**
     * 카카오가 돌려준 오류 식별자(예: KOE010, invalid_client)만 뽑는다 — 원인 파악용. 메시지 원문 · 토큰 · 코드는 남기지 않는다.
     */
    static String kakaoErrorCode(Exception ex) {
        String message = ex.getMessage();
        if (message == null) {
            return "";
        }
        var m = KAKAO_ERROR.matcher(message);
        StringBuilder out = new StringBuilder();
        while (m.find() && out.length() < 30) {
            out.append('.').append(m.group(1) != null ? m.group(1) : m.group(2));
        }
        return out.toString();
    }

    /** 로그인 시작 때 보관한 돌아갈 주소를 꺼내 지운다. 없으면 "/". */
    private static String takeRedirect(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return "/";
        }
        Object target = session.getAttribute(LoginRedirects.SESSION_KEY);
        session.removeAttribute(LoginRedirects.SESSION_KEY);
        return LoginRedirects.safe(target instanceof String s ? s : null);
    }

    static void writeError(HttpServletResponse res, HttpServletRequest req, ObjectMapper mapper, ErrorCode code,
                           String message) throws IOException {
        res.setStatus(code.status().value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(res.getOutputStream(), ErrorResponse.of(code, message, req.getRequestURI(),
                MDC.get(RequestLoggingFilter.MDC_KEY), List.of()));
    }

    /**
     * 카카오 로그인 시작 요청: IP 당 요청 제한(FR-027) 후, {@code redirect} 파라미터를 내부 경로로 검증해 세션에 보관한다.
     */
    static final class LoginStartFilter extends OncePerRequestFilter {

        private final RateLimiter rateLimiter;
        private final ObjectMapper mapper;

        LoginStartFilter(RateLimiter rateLimiter, ObjectMapper mapper) {
            this.rateLimiter = rateLimiter;
            this.mapper = mapper;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !request.getRequestURI().startsWith("/oauth2/authorization/");
        }

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws ServletException, IOException {
            try {
                rateLimiter.check(RateLimiter.Action.LOGIN_START, req.getRemoteAddr());
            } catch (com.example.meetpoint.common.exception.BusinessException e) {
                writeError(res, req, mapper, ErrorCode.TOO_MANY_REQUESTS, e.getMessage());
                return;
            }
            req.getSession(true).setAttribute(LoginRedirects.SESSION_KEY,
                    LoginRedirects.safe(req.getParameter("redirect")));
            chain.doFilter(req, res);
        }
    }
}
