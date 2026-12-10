package com.example.meetpoint.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.meetpoint.common.security.CurrentMember;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;

/** 카카오 응답 → 회원 (001-member FR-003, FR-021): 닉네임만 꺼내고, 세션 principal 에는 회원 id 만. */
class KakaoOAuth2UserServiceTest {

    @Test
    void nicknameFallbacksAndLimit() {
        assertThat(KakaoOAuth2UserService.nickname(Map.of("properties", Map.of("nickname", " 상윤 ")))).isEqualTo("상윤");
        assertThat(KakaoOAuth2UserService.nickname(Map.of("kakao_account",
                Map.of("profile", Map.of("nickname", "천익"))))).isEqualTo("천익");
        assertThat(KakaoOAuth2UserService.nickname(Map.of())).isEqualTo(KakaoOAuth2UserService.DEFAULT_NICKNAME);
        assertThat(KakaoOAuth2UserService.nickname(Map.of("properties", Map.of("nickname", "가".repeat(30)))))
                .hasSize(KakaoOAuth2UserService.NICKNAME_MAX);
    }

    @Test
    void principalCarriesOnlyMemberId() {
        MemberRepository repo = mock(MemberRepository.class);
        when(repo.upsertByKakaoId(eq("12345"), anyString())).thenReturn(7L);
        OAuth2User user = new KakaoOAuth2UserService(repo).toMember(Map.of("id", 12345L,
                "properties", Map.of("nickname", "상윤", "profile_image", "http://x"),
                "kakao_account", Map.of("email", "a@b.c")));
        assertThat(user.getAttributes()).containsOnlyKeys(CurrentMember.ATTRIBUTE);
        assertThat(user.getName()).isEqualTo("7");
    }

    @Test
    void missingKakaoIdIsRejected() {
        assertThatThrownBy(() -> new KakaoOAuth2UserService(mock(MemberRepository.class)).toMember(Map.of()))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
