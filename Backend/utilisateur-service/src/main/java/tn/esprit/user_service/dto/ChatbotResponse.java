package tn.esprit.user_service.dto;

import java.time.LocalDateTime;

public class ChatbotResponse {
    private String intent;
    private String reply;
    private LocalDateTime timestamp;

    public ChatbotResponse() {}

    public ChatbotResponse(String intent, String reply) {
        this.intent = intent;
        this.reply = reply;
        this.timestamp = LocalDateTime.now();
    }

    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }
    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
}
