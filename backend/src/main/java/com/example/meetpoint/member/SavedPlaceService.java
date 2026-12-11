package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.member.MemberDtos.SavedPlaceRequest;
import com.example.meetpoint.member.MemberDtos.SavedPlaceView;
import com.example.meetpoint.member.SavedPlaceRepository.SavedPlace;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 장소 (001-member US4). 회원당 상한(app.member.saved-place-limit, 기본 10). */
@Service
public class SavedPlaceService {

    private final SavedPlaceRepository places;
    private final int limit;

    public SavedPlaceService(SavedPlaceRepository places, @Value("${app.member.saved-place-limit:10}") int limit) {
        this.places = places;
        this.limit = Math.max(1, limit);
    }

    public List<SavedPlaceView> list(Long memberId) {
        return places.list(MemberService.requireLogin(memberId)).stream().map(SavedPlaceService::view).toList();
    }

    @Transactional
    public SavedPlaceView add(Long memberId, SavedPlaceRequest req) {
        long me = MemberService.requireLogin(memberId);
        long id = places.insertWithinLimit(me, limit, req.label().strip(), req.displayName().strip(), req.lat(),
                        req.lng())
                .orElseThrow(() -> new BusinessException(ErrorCode.SAVED_PLACE_LIMIT,
                        "장소는 " + limit + "개까지 저장할 수 있어요."));
        return view(places.find(me, id).orElseThrow());
    }

    public SavedPlaceView update(Long memberId, long id, SavedPlaceRequest req) {
        long me = MemberService.requireLogin(memberId);
        if (!places.update(me, id, req.label().strip(), req.displayName().strip(), req.lat(), req.lng())) {
            throw notFound();
        }
        return view(places.find(me, id).orElseThrow(SavedPlaceService::notFound));
    }

    public void delete(Long memberId, long id) {
        if (!places.delete(MemberService.requireLogin(memberId), id)) {
            throw notFound();
        }
    }

    private static SavedPlaceView view(SavedPlace p) {
        return new SavedPlaceView(p.id(), p.label(), p.displayName(), p.lat(), p.lng());
    }

    /** 남의 장소도 같은 404 — 존재 여부를 알려 주지 않는다. */
    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "장소를 찾을 수 없어요.");
    }
}
