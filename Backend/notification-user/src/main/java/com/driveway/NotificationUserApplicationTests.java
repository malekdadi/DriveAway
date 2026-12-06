package com.driveway.notification_user;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "eureka.client.enabled=false",
        "spring.rabbitmq.host=localhost"
})
class NotificationUserApplicationTests {

    @Test
    void contextLoads() {
    }
}
