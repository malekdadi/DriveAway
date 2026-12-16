package com.driveaway.reservation.exception;

/** Un autre microservice indispensable à l'opération ne répond pas (HTTP 503). */
public class ServiceIndisponibleException extends RuntimeException {
    public ServiceIndisponibleException(String message) {
        super(message);
    }
}
