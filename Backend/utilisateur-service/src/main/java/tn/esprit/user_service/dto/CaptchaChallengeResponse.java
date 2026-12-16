package tn.esprit.user_service.dto;

public class CaptchaChallengeResponse {
    private String captchaId;
    private String question;
    private long expiresInSeconds;

    public CaptchaChallengeResponse() {}

    public CaptchaChallengeResponse(String captchaId, String question, long expiresInSeconds) {
        this.captchaId = captchaId;
        this.question = question;
        this.expiresInSeconds = expiresInSeconds;
    }

    public String getCaptchaId() { return captchaId; }
    public void setCaptchaId(String captchaId) { this.captchaId = captchaId; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public long getExpiresInSeconds() { return expiresInSeconds; }
    public void setExpiresInSeconds(long expiresInSeconds) { this.expiresInSeconds = expiresInSeconds; }
}
