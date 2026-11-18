package com.example.meetpoint;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** DB 없이 애플리케이션 컨텍스트가 뜨는지 확인한다. DB 연결 검증은 README 의 local 프로필 절차로 한다. */
@SpringBootTest
@ActiveProfiles("nodb")
class MeetpointApplicationTests {

	@Test
	void contextLoads() {
	}

}
