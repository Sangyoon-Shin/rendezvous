package com.example.meetpoint.member;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** 회원 API 요청 · 응답 (specs/001-member/contracts/api.md). 카카오 회원번호는 내려주지 않는다. */
public final class MemberDtos {

    private MemberDtos() {
    }

    public record MeView(long id, String nickname, Instant createdAt) {
    }

    /** 닉네임 1~20자 (data-model.md member.nickname). */
    public record UpdateMeRequest(@NotBlank @Size(max = 20) String nickname) {
    }

    /** 개발용 로그인 (research R7). */
    public record DevLoginRequest(@NotBlank @Size(max = 20) String nickname) {
    }
}
