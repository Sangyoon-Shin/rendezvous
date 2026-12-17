package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.SecurityEvents;
import com.example.meetpoint.member.MemberDtos.MeView;
import com.example.meetpoint.member.MemberDtos.MyMeetingView;
import com.example.meetpoint.purpose.Subpurpose;
import java.util.List;
import org.springframework.stereotype.Service;

/** 내 정보 · 내 모임 · 탈퇴 (001-member US1 · US5 · US6). */
@Service
public class MemberService {

    private final MemberRepository members;
    private final KakaoUnlinkClient kakao;

    public MemberService(MemberRepository members, KakaoUnlinkClient kakao) {
        this.members = members;
        this.kakao = kakao;
    }

    /** 로그인 회원 정보. 세션은 있는데 회원이 지워졌으면(다른 기기에서 탈퇴) 로그인이 필요하다고 본다. */
    public MeView me(Long memberId) {
        MemberRepository.Member m = members.findById(requireLogin(memberId))
                .orElseThrow(() -> new BusinessException(ErrorCode.LOGIN_REQUIRED));
        return new MeView(m.id(), m.nickname(), m.createdAt());
    }

    public MeView updateNickname(Long memberId, String nickname) {
        long id = requireLogin(memberId);
        members.updateNickname(id, nickname.strip());
        return me(id);
    }

    /** 내가 주최 · 회원으로 참여한 모임 + 친구가 초대한 모임(role INVITED, W-4), 최신순 (US5). */
    public List<MyMeetingView> myMeetings(Long memberId) {
        return members.myMeetings(requireLogin(memberId)).stream().map(m -> new MyMeetingView(m.shareToken(),
                m.title(), purposeLabel(m.subpurposeCode()), m.host() ? "HOST" : m.invited() ? "INVITED" : "PARTICIPANT",
                m.confirmedAt() == null ? "OPEN" : "CONFIRMED", m.confirmedStationName(), m.createdAt(),
                m.timeDate() == null ? null : m.timeDate().toString(),
                m.timeStartMin() == null ? null : com.example.meetpoint.schedule.Availability.formatTime(m.timeStartMin()),
                m.timeEndMin() == null ? null : com.example.meetpoint.schedule.Availability.formatTime(m.timeEndMin())))
                .toList();
    }

    /**
     * 탈퇴 (US6, FR-008). 확정 전 주최 모임이 있으면 막는다. 회원 삭제(내 장소 · 모임 링크 CASCADE, 참여 연결 SET NULL)
     * 뒤 카카오 연결을 끊는다 — 끊기에 실패해도 랑데부 정보는 지운 상태로 두고 사건만 남긴다. 세션 정리는 호출자가 한다.
     */
    public void withdraw(Long memberId) {
        long id = requireLogin(memberId);
        if (members.activeHostedMeetings(id) > 0) {
            throw new BusinessException(ErrorCode.HOSTING_ACTIVE_MEETINGS);
        }
        String kakaoId = members.kakaoId(id).orElse(null);
        members.delete(id);
        SecurityEvents.record(SecurityEvents.Event.WITHDRAW, id);
        if (kakaoId != null && !kakaoId.startsWith("dev-") && !kakao.unlink(kakaoId)) {
            SecurityEvents.record(SecurityEvents.Event.KAKAO_UNLINK_FAILED, id,
                    kakao.configured() ? "unlink_error" : "admin_key_missing");
        }
    }

    private static String purposeLabel(String code) {
        try {
            return Subpurpose.valueOf(code).label();
        } catch (IllegalArgumentException e) {
            return code;
        }
    }

    public static long requireLogin(Long memberId) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.LOGIN_REQUIRED);
        }
        return memberId;
    }
}
