package com.example.videofeedback;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class VideoFeedbackApplication {

    public static void main(String[] args) {
        SpringApplication.run(VideoFeedbackApplication.class, args);
    }
}
