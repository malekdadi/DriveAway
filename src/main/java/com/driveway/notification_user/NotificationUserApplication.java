package com.driveway.notification_user;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication
@EnableDiscoveryClient
public class NotificationUserApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationUserApplication.class, args);
    }
}
