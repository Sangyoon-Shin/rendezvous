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
     */
    public record FriendView(String code, String nickname, List<Long> groups, int met, boolean favorite) {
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
