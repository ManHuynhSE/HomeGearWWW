package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.OrderItem;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.service.MailService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

class MailServiceTest {

    private static MimeMessage newMessage() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    private CustomerOrder orderWithOneItem() {
        UserAccount customer = new UserAccount("Nguyễn Văn A", "customer@example.com",
                "hash", Role.CUSTOMER);
        CustomerOrder order = new CustomerOrder(customer, BigDecimal.valueOf(230_000),
                "Nguyễn Văn A", "0912345678", "123 Đường ABC", "COD",
                BigDecimal.valueOf(30_000), "token-1");
        ReflectionTestUtils.setField(order, "id", 12L);
        Product product = mock(Product.class);
        when(product.getName()).thenReturn("Đèn bàn LED");
        order.addItem(new OrderItem(product, 2, BigDecimal.valueOf(100_000)));
        return order;
    }

    @Test
    void sendOrderConfirmationBuildsMessageToCustomer() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(newMessage());
        MailService mailService = new MailService(mailSender,
                "shop@homegear.local", "http://localhost:8080");

        assertTrue(mailService.sendOrderConfirmation(orderWithOneItem()));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertEquals("Xác nhận đơn hàng #12 - HomeGear", sent.getSubject());
        assertEquals("customer@example.com", sent.getAllRecipients()[0].toString());
        String content = sent.getContent().toString();
        assertTrue(content.contains("Đèn bàn LED"));
        assertTrue(content.contains("/orders/12"));
    }

    @Test
    void sendPasswordResetBuildsLinkWithToken() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(newMessage());
        MailService mailService = new MailService(mailSender,
                "shop@homegear.local", "http://localhost:8080");
        UserAccount account = new UserAccount("Nguyễn Văn A", "customer@example.com",
                "hash", Role.CUSTOMER);

        assertTrue(mailService.sendPasswordReset(account, "abc123token"));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertEquals("Đặt lại mật khẩu - HomeGear", sent.getSubject());
        assertEquals("customer@example.com", sent.getAllRecipients()[0].toString());
        assertTrue(sent.getContent().toString()
                .contains("http://localhost:8080/reset-password?token=abc123token"));
    }

    @Test
    void skipsSendingWhenNoSenderConfigured() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MailService mailService = new MailService(mailSender, "", "http://localhost:8080");

        assertFalse(mailService.sendOrderConfirmation(orderWithOneItem()));
        assertFalse(mailService.sendPasswordReset(
                new UserAccount("A", "a@example.com", "hash", Role.CUSTOMER), "tok"));

        verify(mailSender, never()).createMimeMessage();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void returnsFalseWhenSmtpFailsInsteadOfThrowing() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(newMessage());
        org.mockito.Mockito.doThrow(new RuntimeException("535 auth failed"))
                .when(mailSender).send(any(MimeMessage.class));
        MailService mailService = new MailService(mailSender,
                "shop@homegear.local", "http://localhost:8080");

        assertFalse(mailService.sendOrderConfirmation(orderWithOneItem()));
    }
}
