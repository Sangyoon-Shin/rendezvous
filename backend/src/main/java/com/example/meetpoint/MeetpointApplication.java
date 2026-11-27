package com.example.meetpoint;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
@ConfigurationPropertiesScan
@org.springframework.scheduling.annotation.EnableScheduling
public class MeetpointApplication {

	/** 이 인자를 주면 DB 마이그레이션(Flyway)만 적용하고 끝낸다. 새 PC 설정 스크립트(scripts/setup.sh)용. */
	static final String MIGRATE_ONLY = "--migrate-only";

	public static void main(String[] args) {
		if (java.util.Arrays.asList(args).contains(MIGRATE_ONLY)) {
			SpringApplication app = new SpringApplication(MeetpointApplication.class);
			app.setWebApplicationType(WebApplicationType.NONE);
			ConfigurableApplicationContext ctx = app.run(args);
			System.exit(SpringApplication.exit(ctx));
		}
		SpringApplication.run(MeetpointApplication.class, args);
	}

}
