package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import iuh.fit.demoprj.model.entity.CustomerAddress;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CustomerAddressRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

class AccountServiceP5Test {

    private UserAccountRepository accountRepository;
    private CustomerAddressRepository addressRepository;
    private PasswordEncoder passwordEncoder;
    private AccountService accountService;

    private UserAccount customer;

    @BeforeEach
    void setUp() {
        accountRepository = mock(UserAccountRepository.class);
        addressRepository = mock(CustomerAddressRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        accountService = new AccountService(accountRepository, addressRepository, passwordEncoder);

        customer = new UserAccount("Nguyễn Văn A", "customer@example.com", "encoded-old-pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(customer, "id", 1L);
        when(accountRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(customer));
        when(accountRepository.save(any(UserAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(addressRepository.save(any(CustomerAddress.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void updateProfileUpdatesFieldsSuccessfully() {
        UserAccount updated = accountService.updateProfile("customer@example.com", "Nguyễn Văn B", "0912345678", "123 Đường ABC, Hà Nội");
        assertEquals("Nguyễn Văn B", updated.getFullName());
        assertEquals("0912345678", updated.getPhone());
        assertEquals("123 Đường ABC, Hà Nội", updated.getAddress());
        verify(accountRepository).save(customer);
    }

    @Test
    void updateProfileRejectsInvalidPhone() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                accountService.updateProfile("customer@example.com", "Nguyễn Văn B", "invalid-phone", "123 Đường ABC"));
        assertTrue(ex.getMessage().contains("Số điện thoại không hợp lệ"));
    }

    @Test
    void changePasswordSucceedsWithValidCredentials() {
        when(passwordEncoder.matches("OldPassword123", "encoded-old-pass")).thenReturn(true);
        when(passwordEncoder.matches("NewPassword456", "encoded-old-pass")).thenReturn(false);
        when(passwordEncoder.encode("NewPassword456")).thenReturn("encoded-new-pass");

        accountService.changePassword("customer@example.com", "OldPassword123", "NewPassword456", "NewPassword456");

        assertEquals("encoded-new-pass", customer.getPassword());
        verify(accountRepository).save(customer);
    }

    @Test
    void changePasswordRejectsWrongCurrentPassword() {
        when(passwordEncoder.matches("WrongPassword", "encoded-old-pass")).thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                accountService.changePassword("customer@example.com", "WrongPassword", "NewPassword456", "NewPassword456"));
        assertEquals("Mật khẩu hiện tại không chính xác.", ex.getMessage());
    }

    @Test
    void changePasswordRejectsMismatchConfirmation() {
        when(passwordEncoder.matches("OldPassword123", "encoded-old-pass")).thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                accountService.changePassword("customer@example.com", "OldPassword123", "NewPassword456", "MismatchPass"));
        assertEquals("Xác nhận mật khẩu mới không khớp.", ex.getMessage());
    }

    @Test
    void addAddressFirstAddressIsAutomaticallyDefault() {
        when(addressRepository.countByCustomerId(1L)).thenReturn(0L);

        CustomerAddress address = accountService.addAddress("customer@example.com", "Nguyễn Văn A", "0987654321", "Số 1 Đường X", false);

        assertTrue(address.isDefault());
        assertEquals("0987654321", address.getPhone());
        verify(addressRepository).save(any(CustomerAddress.class));
    }

    @Test
    void addAddressDefaultResetsExistingDefaults() {
        when(addressRepository.countByCustomerId(1L)).thenReturn(1L);

        CustomerAddress address = accountService.addAddress("customer@example.com", "Nguyễn Văn A", "0987654321", "Số 2 Đường Y", true);

        assertTrue(address.isDefault());
        verify(addressRepository).resetDefaultByCustomerId(1L);
        verify(addressRepository).save(any(CustomerAddress.class));
    }

    @Test
    void deleteAddressPromotesNextAddressWhenDefaultDeleted() {
        CustomerAddress addr1 = new CustomerAddress(customer, "Người nhận 1", "0912345678", "Địa chỉ 1", true);
        ReflectionTestUtils.setField(addr1, "id", 10L);
        CustomerAddress addr2 = new CustomerAddress(customer, "Người nhận 2", "0912345679", "Địa chỉ 2", false);
        ReflectionTestUtils.setField(addr2, "id", 11L);

        when(addressRepository.findByIdAndCustomerId(10L, 1L)).thenReturn(Optional.of(addr1));
        when(addressRepository.findByCustomerIdOrderByIsDefaultDescCreatedAtDesc(1L)).thenReturn(List.of(addr2));

        accountService.deleteAddress("customer@example.com", 10L);

        verify(addressRepository).delete(addr1);
        assertTrue(addr2.isDefault());
        verify(addressRepository).save(addr2);
    }
}
