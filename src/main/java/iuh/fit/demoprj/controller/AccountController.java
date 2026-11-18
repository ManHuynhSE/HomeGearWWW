package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.service.AccountService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AccountController {
    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/register")
    public String registerForm() {
        return "register";
    }

    @PostMapping("/register")
    public String register(@RequestParam String fullName, @RequestParam String email,
                            @RequestParam String password, Model model) {
        try {
            if (fullName.isBlank() || email.isBlank() || password.length() < 8) {
                throw new IllegalArgumentException("Họ tên, email bắt buộc nhập; mật khẩu tối thiểu 8 ký tự.");
            }
            accountService.register(fullName, email, password);
            return "redirect:/login?registered";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            return "register";
        }
    }

    @GetMapping({"/account", "/account/profile"})
    public String profile(Authentication authentication, Model model) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return "redirect:/login";
        }
        UserAccount user = accountService.getByEmail(authentication.getName());
        model.addAttribute("user", user);
        return "account-profile";
    }

    @PostMapping("/account/profile")
    public String updateProfile(@RequestParam String fullName,
                                @RequestParam(required = false) String phone,
                                @RequestParam(required = false) String address,
                                Authentication authentication,
                                RedirectAttributes redirectAttributes) {
        try {
            accountService.updateProfile(authentication.getName(), fullName, phone, address);
            redirectAttributes.addFlashAttribute("profileSuccess", "Cập nhật thông tin cá nhân thành công.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("profileError", ex.getMessage());
        }
        return "redirect:/account/profile";
    }

    @PostMapping("/account/password")
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 Authentication authentication,
                                 RedirectAttributes redirectAttributes) {
        try {
            accountService.changePassword(authentication.getName(), currentPassword, newPassword, confirmPassword);
            redirectAttributes.addFlashAttribute("passwordSuccess", "Đổi mật khẩu thành công.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("passwordError", ex.getMessage());
        }
        return "redirect:/account/profile";
    }

    @GetMapping("/account/addresses")
    public String addresses(Authentication authentication, Model model) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return "redirect:/login";
        }
        model.addAttribute("user", accountService.getByEmail(authentication.getName()));
        model.addAttribute("addresses", accountService.getAddresses(authentication.getName()));
        return "account-addresses";
    }

    @PostMapping("/account/addresses")
    public String addAddress(@RequestParam String recipientName,
                             @RequestParam String phone,
                             @RequestParam String addressDetail,
                             @RequestParam(defaultValue = "false") boolean isDefault,
                             Authentication authentication,
                             RedirectAttributes redirectAttributes) {
        try {
            accountService.addAddress(authentication.getName(), recipientName, phone, addressDetail, isDefault);
            redirectAttributes.addFlashAttribute("successMessage", "Đã thêm địa chỉ nhận hàng mới.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/account/addresses";
    }

    @PostMapping("/account/addresses/{id}/edit")
    public String editAddress(@PathVariable Long id,
                              @RequestParam String recipientName,
                              @RequestParam String phone,
                              @RequestParam String addressDetail,
                              @RequestParam(defaultValue = "false") boolean isDefault,
                              Authentication authentication,
                              RedirectAttributes redirectAttributes) {
        try {
            accountService.updateAddress(authentication.getName(), id, recipientName, phone, addressDetail, isDefault);
            redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật thông tin địa chỉ.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/account/addresses";
    }

    @PostMapping("/account/addresses/{id}/delete")
    public String deleteAddress(@PathVariable Long id,
                                Authentication authentication,
                                RedirectAttributes redirectAttributes) {
        try {
            accountService.deleteAddress(authentication.getName(), id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa địa chỉ thành công.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/account/addresses";
    }

    @PostMapping("/account/addresses/{id}/default")
    public String setDefaultAddress(@PathVariable Long id,
                                    Authentication authentication,
                                    RedirectAttributes redirectAttributes) {
        try {
            accountService.setDefaultAddress(authentication.getName(), id);
            redirectAttributes.addFlashAttribute("successMessage", "Đã thiết lập địa chỉ mặc định.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/account/addresses";
    }
}
