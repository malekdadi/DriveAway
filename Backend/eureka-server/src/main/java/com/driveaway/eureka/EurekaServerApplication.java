package com.driveaway.eureka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;
import org.springframework.context.annotation.Bean;

import java.net.InetAddress;

@SpringBootApplication
@EnableEurekaServer
public class EurekaServerApplication {

    private static final Logger log = LoggerFactory.getLogger(EurekaServerApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(EurekaServerApplication.class, args);
    }

    @Bean
    public CommandLineRunner printEurekaDashboardInfo() {
        return args -> {
            String ip = InetAddress.getLocalHost().getHostAddress();
            log.info("====================================================================");
            log.info("📡 Eureka Discovery Server is RUNNING!");
            log.info("🌐 Local Dashboard:   http://localhost:8761");
            log.info("🌐 Network Dashboard: http://{}:8761", ip);
            log.info("🎯 Client Target URL: http://{}:8761/eureka/", ip);
            log.info("====================================================================");
        };
    }
}
