package com.example.meetpoint.member;

import com.example.meetpoint.common.security.CurrentMember;
import java.util.Map;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

/**
 * 카카오 사용자 정보 → 랑데부 회원 (001-member research R1).
 *
 * <ul>
 *   <li>카카오 응답에서 회원번호({@code id})와 닉네임만 꺼낸다 (FR-003). 나머지 속성은 버린다.</li>
 *   <li>카카오 액세스 토큰은 이 호출 안에서 사용자 정보를 받는 데만 쓰이고 저장하지 않는다
 *       ({@link NoStoreAuthorizedClientRepository}, FR-021).</li>
 *   <li>세션에는 랑데부 회원 id 하나만 들어간다 ({@link CurrentMember#principal}).</li>
 * </ul>
 */
@Service
public class KakaoOAuth2UserService extends DefaultOAuth2UserService {

    static final String DEFAULT_NICKNAME = "랑데부 회원";
    static final int NICKNAME_MAX = 20;

    private final MemberRepository members;

    public KakaoOAuth2UserService(MemberRepository members) {
        this.members = members;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        return toMember(super.loadUser(request).getAttributes());
    }

    /** 카카오 사용자 정보 속성으로 회원을 찾거나 만들고, 회원 id 만 담은 principal 을 돌려준다. */
    OAuth2User toMember(Map<String, Object> kakao) {
        Object id = kakao.get("id");
        if (id == null || String.valueOf(id).isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"));
        }
        long memberId = members.upsertByKakaoId(String.valueOf(id), nickname(kakao));
        return CurrentMember.principal(memberId);
    }

    /** properties.nickname → kakao_account.profile.nickname 순서. 없으면 기본값, 20자 넘으면 자른다. */
    @SuppressWarnings("unchecked")
    static String nickname(Map<String, Object> kakao) {
        String nick = null;
        if (kakao.get("properties") instanceof Map<?, ?> props && props.get("nickname") instanceof String s) {
            nick = s;
        } else if (kakao.get("kakao_account") instanceof Map<?, ?> account
                && account.get("profile") instanceof Map<?, ?> profile && profile.get("nickname") instanceof String s) {
            nick = s;
        }
        if (nick == null || nick.isBlank()) {
            return DEFAULT_NICKNAME;
        }
        nick = nick.strip();
        return nick.codePointCount(0, nick.length()) <= NICKNAME_MAX ? nick
                : nick.substring(0, nick.offsetByCodePoints(0, NICKNAME_MAX));
    }
}
