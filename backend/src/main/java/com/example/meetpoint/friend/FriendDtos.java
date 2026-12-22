package com.example.meetpoint.friend;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 친구 API 요청 · 응답 (specs/002-friends plan "API"). 친구를 가리킬 때는 회원 번호가 아니라 친구 코드를 쓴다.
 * 응답에 출발지 · 내 장소 · 회원 번호는 넣지 않는다 (spec SC-003).
 */
public final class FriendDtos {

    private FriendDtos() {
    }

    public record CodeRequest(@NotBlank @Size(max = 12) String code) {
    }

    public record GroupRequest(@NotBlank @Size(max = 12) String name) {
    }

    public record GroupsRequest(@NotNull @Size(max = 20) List<@NotNull Long> groupIds) {
    }

    public record InviteRequest(@NotNull @Size(min = 1, max = 30) List<@NotBlank @Size(max = 12) String> codes) {
    }

    /**
     * @param met      올해 함께 확정된 모임 수 (순위 기준, 같은 모임 참여자끼리 서로 +1)
     * @param favorite 내가 즐겨찾기 했는지 (나만 봄)
     * @param lastMet  마지막으로 함께한 약속 날짜 "YYYY-MM-DD" (오늘까지, 없으면 null)
     */
    public record FriendView(String code, String nickname, List<Long> groups, int met, boolean favorite, String lastMet) {
    }

    /**
     * 친구와 함께한 확정 모임. 날짜가 오늘보다 뒤면 다가오는 약속이다.
     *
     * @param start      약속 시작 "HH:mm" (정하지 않은 모임은 null)
     * @param with       나와 그 친구를 뺀 참여자
     * @param shareToken 내가 가진 모임 링크 (없으면 null)
     */
    public record SharedMeeting(String title, String purposeLabel, String date, String start, String place,
                                List<Companion> with, String shareToken) {
    }

    /** @param code 내 친구일 때만 (프로필 사진용), 아니면 null */
    public record Companion(String nickname, String code) {
    }

    public record MembersRequest(@NotNull @Size(max = 200) List<@NotBlank @Size(max = 12) String> codes) {
    }

    public record FavoriteRequest(@NotNull Boolean favorite) {
    }

    public record PersonView(String code, String nickname) {
    }

    public record GroupView(long id, String name, int count) {
    }

    /** 친구 화면 한 번에: 내 코드, 친구(순위 순), 받은 · 보낸 요청, 내 그룹. */
    public record FriendsView(String code, List<FriendView> friends, List<PersonView> received, List<PersonView> sent,
                              List<GroupView> groups) {
    }

    /** @param status FRIENDS (상대가 먼저 요청해서 바로 친구) | REQUESTED */
    public record RequestResult(String status, PersonView person) {
    }

    public record InviteResult(int invited) {
    }
}
