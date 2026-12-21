package com.example.meetpoint.member;

import com.example.meetpoint.common.exception.BusinessException;
import com.example.meetpoint.common.exception.ErrorCode;
import com.example.meetpoint.common.security.CurrentMember;
import com.example.meetpoint.common.security.RateLimiter;
import com.example.meetpoint.friend.FriendRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 프로필 사진 (12-21 상윤). 화면이 256px 정사각형으로 줄여 PNG · JPEG · WebP 로 올린다 (본문 = 이미지 바이트).
 * 내용은 파일 앞부분(매직 바이트)으로 확인하고, 그 외 형식(SVG 등)은 받지 않는다 — 다른 사람 화면에서 스크립트가 돌지 않게.
 * 내 사진은 나만, 친구 사진은 친구만 볼 수 있다.
 */
@RestController
@RequestMapping("/api/me")
public class AvatarController {

    static final int MAX_BYTES = 300 * 1024;

    private final AvatarRepository avatars;
    private final FriendRepository friends;
    private final RateLimiter rateLimiter;

    public AvatarController(AvatarRepository avatars, FriendRepository friends, RateLimiter rateLimiter) {
        this.avatars = avatars;
        this.friends = friends;
        this.rateLimiter = rateLimiter;
    }

    /** { version } — 사진이 없으면 version null. 화면이 이미지 주소 뒤에 붙여 바뀐 사진을 다시 받는다 */
    @GetMapping("/avatar/info")
    public ResponseEntity<Map<String, Long>> info() {
        long me = MemberService.requireLogin(CurrentMember.id());
        java.util.HashMap<String, Long> body = new java.util.HashMap<>();
        body.put("version", avatars.version(me).orElse(null));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @GetMapping("/avatar")
    public ResponseEntity<byte[]> mine() {
        return image(MemberService.requireLogin(CurrentMember.id()));
    }

    // 머리글 형식(Content-Type)은 믿지 않고 내용으로만 확인한다 — 아무 형식으로 와도 400 으로 거절
    @PutMapping("/avatar")
    public ResponseEntity<Void> upload(@RequestBody byte[] body, HttpServletRequest http) {
        long me = MemberService.requireLogin(CurrentMember.id());
        rateLimiter.check(RateLimiter.Action.MEMBER_WRITE, http.getRemoteAddr());
        if (body == null || body.length == 0 || body.length > MAX_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진은 300KB 이하로 올려 주세요.");
        }
        String type = sniff(body);
        if (type == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "PNG · JPEG · WebP 사진만 올릴 수 있어요.");
        }
        avatars.save(me, type, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/avatar")
    public ResponseEntity<Void> remove(HttpServletRequest http) {
        long me = MemberService.requireLogin(CurrentMember.id());
        rateLimiter.check(RateLimiter.Action.MEMBER_WRITE, http.getRemoteAddr());
        avatars.delete(me);
        return ResponseEntity.noContent().build();
    }

    /** 친구의 사진 — 친구가 아니면(없는 코드 포함) 404 */
    @GetMapping("/friends/{code}/avatar")
    public ResponseEntity<byte[]> friend(@PathVariable String code) {
        long me = MemberService.requireLogin(CurrentMember.id());
        FriendRepository.Person p = friends.byCode(code).filter(x -> friends.areFriends(me, x.id()))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "사진이 없어요."));
        return image(p.id());
    }

    private ResponseEntity<byte[]> image(long memberId) {
        return avatars.find(memberId)
                .map(a -> ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
                        .header("X-Content-Type-Options", "nosniff")
                        .contentType(MediaType.parseMediaType(a.contentType())).body(a.data()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** 파일 앞부분으로 형식 확인 */
    static String sniff(byte[] b) {
        if (b.length > 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return MediaType.IMAGE_PNG_VALUE;
        }
        if (b.length > 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
