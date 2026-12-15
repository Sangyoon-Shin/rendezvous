package com.example.meetpoint.member;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

    /**
     * 내 장소 추가 · 수정 (data-model.md saved_place.label · saved_place.display_name, 좌표 범위는 출발지와 같음).
     */
    public record SavedPlaceRequest(@NotBlank @Size(max = 20) String label,
                                    @NotBlank @Size(max = 100) String displayName,
                                    @NotNull @DecimalMin("33.0") @DecimalMax("39.0") Double lat,
                                    @NotNull @DecimalMin("124.0") @DecimalMax("132.0") Double lng) {
    }

    /** 본인에게만 내려준다 (좌표 포함, research R10). */
    public record SavedPlaceView(long id, String label, String displayName, double lat, double lng) {
    }

    /**
     * 내 모임 한 줄 (contracts/api.md 4절). shareToken 은 이 회원이 만들거나 참여할 때 이미 가진 값을
     * member_meeting_link 에서 꺼낸다 (research R11). 본인 목록에만 내려준다.
     *
     * @param role   HOST | PARTICIPANT
     * @param status OPEN | CONFIRMED
     */
    /**
     * @param timeDate 확정된 약속 날짜 "YYYY-MM-DD" · timeStart · timeEnd "HH:mm" (확정 전이면 null, W-5 FR-031 · W-8 FR-017)
     */
    public record MyMeetingView(String shareToken, String title, String purposeLabel, String role, String status,
                                String confirmedStationName, Instant createdAt, String timeDate, String timeStart,
                                String timeEnd) {
    }
}
