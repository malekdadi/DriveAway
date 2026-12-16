package tn.driveaway.paiementtest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tn.driveaway.paiementtest.consumer.PaiementConsumer;

@SpringBootTest(properties = {
    "spring.rabbitmq.listener.simple.auto-startup=false",
    "spring.rabbitmq.listener.direct.auto-startup=false"
})
class PaiementConsumerApplicationTests {

    @Autowired
    private PaiementConsumer consumer;

    @Test
    void contextLoads() {
        assertThat(consumer).isNotNull();
    }
}
