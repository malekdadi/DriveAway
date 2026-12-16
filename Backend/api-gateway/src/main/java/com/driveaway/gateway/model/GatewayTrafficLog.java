package com.driveaway.gateway.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class GatewayTrafficLog {
    private String timestamp;
    private String method;
    private String path;
    private String clientIp;
    private int status;
    private long durationMs;
    private String targetService;

    public GatewayTrafficLog() {}

    public GatewayTrafficLog(String method, String path, String clientIp, int status, long durationMs, String targetService) {
        this.timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        this.method = method;
        this.path = path;
        this.clientIp = clientIp;
        this.status = status;
        this.durationMs = durationMs;
        this.targetService = targetService;
    }

    public String getTimestamp() { return timestamp; }
    public String getMethod() { return method; }
    public String getPath() { return path; }
    public String getClientIp() { return clientIp; }
    public int getStatus() { return status; }
    public long getDurationMs() { return durationMs; }
    public String getTargetService() { return targetService; }
}
