package iuh.fit.demoprj.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Sản phẩm không tồn tại hoặc đã ngừng kinh doanh (đã ẩn).
 * Kế thừa {@link IllegalArgumentException} để các khối catch (IllegalArgumentException)
 * hiện có (thêm vào giỏ hàng, lưu sản phẩm ở admin...) vẫn hoạt động như cũ;
 * đồng thời {@code @ResponseStatus} biến nó thành 404 khi thoát ra ngoài controller
 * thay vì 500 như trước.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProductNotFoundException extends IllegalArgumentException {

    public ProductNotFoundException(String message) {
        super(message);
    }
}
