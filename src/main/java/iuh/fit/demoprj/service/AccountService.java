package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.*;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class AccountService {
    private final UserAccountRepository repository;
    private final CustomerAddressRepository addressRepository;
    private final PasswordEncoder passwordEncoder;

    public AccountService(UserAccountRepository repository,
                          CustomerAddressRepository addressRepository,
                          PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.addressRepository = addressRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserAccount register(String fullName, String email, String rawPassword) {
        String normalizedEmail = email.trim().toLowerCase();
        if (repository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("Email đã được sử dụng.");
        }
        return repository.save(new UserAccount(fullName.trim(), normalizedEmail,
                passwordEncoder.encode(rawPassword), Role.CUSTOMER));
    }

    public UserAccount getByEmail(String email) {
        return repository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
    }

    @Transactional
    public UserAccount updateProfile(String email, String fullName, String phone, String address) {
        UserAccount account = getByEmail(email);
        if (fullName == null || fullName.isBlank() || fullName.trim().length() > 120) {
            throw new IllegalArgumentException("Họ và tên không được để trống (tối đa 120 ký tự).");
        }
        account.setFullName(fullName.trim());

        if (phone != null && !phone.isBlank()) {
            validatePhone(phone);
            account.setPhone(normalizePhone(phone));
        } else {
            account.setPhone(null);
        }

        if (address != null && !address.isBlank()) {
            if (address.trim().length() > 500) {
                throw new IllegalArgumentException("Địa chỉ không được vượt quá 500 ký tự.");
            }
            account.setAddress(address.trim());
        } else {
            account.setAddress(null);
        }

        return repository.save(account);
    }

    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword, String confirmPassword) {
        UserAccount account = getByEmail(email);
        if (currentPassword == null || currentPassword.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mật khẩu hiện tại.");
        }
        if (!passwordEncoder.matches(currentPassword, account.getPassword())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại không chính xác.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("Mật khẩu mới phải có tối thiểu 8 ký tự.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("Xác nhận mật khẩu mới không khớp.");
        }
        if (passwordEncoder.matches(newPassword, account.getPassword())) {
            throw new IllegalArgumentException("Mật khẩu mới không được trùng với mật khẩu hiện tại.");
        }
        account.setPassword(passwordEncoder.encode(newPassword));
        repository.save(account);
    }

    public List<CustomerAddress> getAddresses(String email) {
        UserAccount customer = getByEmail(email);
        return addressRepository.findByCustomerIdOrderByIsDefaultDescCreatedAtDesc(customer.getId());
    }

    public Optional<CustomerAddress> getDefaultAddress(String email) {
        UserAccount customer = getByEmail(email);
        return addressRepository.findFirstByCustomerIdAndIsDefaultTrue(customer.getId());
    }

    @Transactional
    public CustomerAddress addAddress(String email, String recipientName, String phone, String addressDetail, boolean isDefault) {
        UserAccount customer = getByEmail(email);
        validateAddressDetails(recipientName, phone, addressDetail);
        boolean makeDefault = isDefault || addressRepository.countByCustomerId(customer.getId()) == 0;
        if (makeDefault) {
            addressRepository.resetDefaultByCustomerId(customer.getId());
        }
        return addressRepository.save(new CustomerAddress(customer, recipientName.trim(), normalizePhone(phone), addressDetail.trim(), makeDefault));
    }

    @Transactional
    public CustomerAddress updateAddress(String email, Long addressId, String recipientName, String phone, String addressDetail, boolean isDefault) {
        UserAccount customer = getByEmail(email);
        CustomerAddress address = addressRepository.findByIdAndCustomerId(addressId, customer.getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ."));
        validateAddressDetails(recipientName, phone, addressDetail);

        if (isDefault && !address.isDefault()) {
            addressRepository.resetDefaultByCustomerId(customer.getId());
            address.setDefault(true);
        } else if (!isDefault && address.isDefault()) {
            long count = addressRepository.countByCustomerId(customer.getId());
            if (count > 1) {
                address.setDefault(false);
            }
        }
        address.setRecipientName(recipientName.trim());
        address.setPhone(normalizePhone(phone));
        address.setAddressDetail(addressDetail.trim());
        return addressRepository.save(address);
    }

    @Transactional
    public void deleteAddress(String email, Long addressId) {
        UserAccount customer = getByEmail(email);
        CustomerAddress address = addressRepository.findByIdAndCustomerId(addressId, customer.getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ."));
        boolean wasDefault = address.isDefault();
        addressRepository.delete(address);
        if (wasDefault) {
            List<CustomerAddress> remaining = addressRepository.findByCustomerIdOrderByIsDefaultDescCreatedAtDesc(customer.getId());
            if (!remaining.isEmpty()) {
                CustomerAddress first = remaining.get(0);
                first.setDefault(true);
                addressRepository.save(first);
            }
        }
    }

    @Transactional
    public void setDefaultAddress(String email, Long addressId) {
        UserAccount customer = getByEmail(email);
        CustomerAddress address = addressRepository.findByIdAndCustomerId(addressId, customer.getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ."));
        addressRepository.resetDefaultByCustomerId(customer.getId());
        address.setDefault(true);
        addressRepository.save(address);
    }

    private void validateAddressDetails(String recipientName, String phone, String addressDetail) {
        if (recipientName == null || recipientName.isBlank() || recipientName.trim().length() > 120) {
            throw new IllegalArgumentException("Họ tên người nhận không được để trống (tối đa 120 ký tự).");
        }
        validatePhone(phone);
        if (addressDetail == null || addressDetail.isBlank() || addressDetail.trim().length() > 500) {
            throw new IllegalArgumentException("Địa chỉ chi tiết không được để trống (tối đa 500 ký tự).");
        }
    }

    private void validatePhone(String phone) {
        String normalized = normalizePhone(phone);
        if (!normalized.matches("^(0\\d{9,10}|\\+84\\d{9,10})$")) {
            throw new IllegalArgumentException("Số điện thoại không hợp lệ (ví dụ: 0912345678 hoặc +84912345678).");
        }
    }

    private String normalizePhone(String phone) {
        return phone == null ? "" : phone.replaceAll("[\\s().-]", "");
    }
}
