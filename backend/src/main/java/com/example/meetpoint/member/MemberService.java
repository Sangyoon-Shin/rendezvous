package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.member.MemberDtos.MeView;
import org.springframework.stereotype.Service;

/** 내 정보 (001-member US1 · US6). */
@Service
public class MemberService {

    private final MemberRepository members;

    public MemberService(MemberRepository members) {
        this.members = members;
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

    static long requireLogin(Long memberId) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.LOGIN_REQUIRED);
        }
        return memberId;
    }
}
