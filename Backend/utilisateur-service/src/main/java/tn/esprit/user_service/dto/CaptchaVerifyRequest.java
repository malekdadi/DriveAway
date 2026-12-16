package tn.esprit.user_service.dto;

public class CaptchaVerifyRequest {
    private String captchaId;
    private String answer;

    public String getCaptchaId() { return captchaId; }
    public void setCaptchaId(String captchaId) { this.captchaId = captchaId; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
}
