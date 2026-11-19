package com.example.meetpoint;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@org.springframework.scheduling.annotation.EnableScheduling
public class MeetpointApplication {

	public static void main(String[] args) {
		SpringApplication.run(MeetpointApplication.class, args);
	}

}
