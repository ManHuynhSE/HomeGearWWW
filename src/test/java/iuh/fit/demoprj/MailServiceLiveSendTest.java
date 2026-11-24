package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertFalse;

import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Manual check only: sends a real email through the configured Gmail SMTP
 * account to itself. Skipped by the normal test run; enable explicitly with
 * {@code -Dhomegear.mail.live-test=true}.
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "homegear.mail.live-test", matches = "true")
class MailServiceLiveSendTest {

    @Autowired
    private JavaMailSender mailSender;

    @Value("${homegear.mail.from:}")
    private String from;

    @Test
    void sendsRealTestEmailToSelf() throws Exception {
        assertFalse(from.isBlank(), "MAIL_USERNAME chưa cấu hình trong .env");
        MimeMessage message = mailSender.createMimeMessage();
        message.setFrom(from);
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(from));
        message.setSubject("[HomeGear] Kiểm tra cấu hình email", "UTF-8");
        message.setText("Đây là email kiểm tra cấu hình Gmail SMTP của HomeGear. "
                + "Nếu bạn đọc được email này, cấu hình gửi mail đã đúng.", "UTF-8");
        mailSender.send(message);
    }
}
