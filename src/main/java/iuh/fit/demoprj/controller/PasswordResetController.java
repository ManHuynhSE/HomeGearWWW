package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.service.PasswordResetService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PasswordResetController {
    //
    private final PasswordResetService passwordResetService;

    public PasswordResetController(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordForm() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPassword(@RequestParam String email, Model model) {
        passwordResetService.requestReset(email);
        model.addAttribute("message",
                "Nếu email này đã được đăng ký, chúng tôi đã gửi liên kết đặt lại mật khẩu. "
                        + "Vui lòng kiểm tra hộp thư (kể cả thư mục Spam).");
        return "forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPasswordForm(@RequestParam(required = false) String token, Model model) {
        if (!passwordResetService.isValidToken(token)) {
            model.addAttribute("error", "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn. "
                    + "Vui lòng yêu cầu liên kết mới.");
            model.addAttribute("showForm", false);
        } else {
            model.addAttribute("token", token);
            model.addAttribute("showForm", true);
        }
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPassword(@RequestParam String token,
                                @RequestParam String newPassword,
                                @RequestParam String confirmPassword,
                                Model model) {
        try {
            passwordResetService.resetPassword(token, newPassword, confirmPassword);
            return "redirect:/login?reset";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            model.addAttribute("token", token);
            model.addAttribute("showForm", passwordResetService.isValidToken(token));
            return "reset-password";
        }
    }
}
