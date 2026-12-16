package com.driveaway.maintenance_service.config;

import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeignConfig {

    @Bean
    public ErrorDecoder errorDecoder() {
        return (methodKey, response) -> {
            if (response.status() == 404) {
                return new ResourceNotFoundException("Ressource distante introuvable (" + methodKey + ")");
            }
            return new ErrorDecoder.Default().decode(methodKey, response);
        };
    }

    @Bean
    public Retryer retryer() {
        return new Retryer.Default(100, 1000, 3);
    }
}
