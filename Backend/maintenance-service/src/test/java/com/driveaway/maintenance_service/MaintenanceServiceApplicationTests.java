package com.driveaway.maintenance_service;

import com.driveaway.maintenance_service.client.ReservationClient;
import com.driveaway.maintenance_service.client.VehiculeClient;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

@SpringBootTest
class MaintenanceServiceApplicationTests {

    // Mocks nécessaires pour éviter BeanCreationException au démarrage
    // (Feign tente de se connecter à Eureka/services distants au boot)
    @MockBean private RabbitTemplate    rabbitTemplate;
    @MockBean private VehiculeClient    vehiculeClient;
    @MockBean private ReservationClient reservationClient;

    @Test
    void contextLoads() {
    }
}
