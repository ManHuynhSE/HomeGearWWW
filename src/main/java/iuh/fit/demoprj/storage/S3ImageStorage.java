package iuh.fit.demoprj.storage;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
public class S3ImageStorage {
    private static final long DEFAULT_MAX_IMAGE_SIZE = 5 * 1024 * 1024;

    private final S3Client s3;
    private final String bucket;
    private final String region;

    public S3ImageStorage(S3Client s3,
                          @Value("${homegear.storage.s3.bucket:}") String bucket,
                          @Value("${homegear.storage.s3.region:ap-southeast-1}") String region) {
        this.s3 = s3;
        this.bucket = bucket == null ? "" : bucket.trim();
        this.region = region;
    }

    public StoredImage uploadProductImage(Long productId, MultipartFile file) {
        requireConfiguredBucket();
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException("Mã sản phẩm không hợp lệ.");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ảnh để tải lên.");
        }
        if (file.getSize() > DEFAULT_MAX_IMAGE_SIZE) {
            throw new IllegalArgumentException("Mỗi ảnh không được vượt quá 5 MB.");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể đọc nội dung ảnh tải lên.", exception);
        }
        ImageFormat format = detectFormat(content);
        if (format == null) {
            throw new IllegalArgumentException("Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP hợp lệ.");
        }
        String key = "products/" + productId + "/" + UUID.randomUUID() + "." + format.extension();
        s3.putObject(PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(format.contentType())
                        .cacheControl("public, max-age=31536000, immutable")
                        .build(),
                RequestBody.fromBytes(content));
        return new StoredImage(key, publicUrl(key));
    }

    public void delete(String key) {
        requireConfiguredBucket();
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Object key không hợp lệ.");
        }
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    private void requireConfiguredBucket() {
        if (bucket.isBlank()) {
            throw new IllegalStateException("Chưa cấu hình S3_BUCKET để lưu ảnh sản phẩm.");
        }
    }

    private String publicUrl(String key) {
        String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("%2F", "/");
        return "https://s3." + region + ".amazonaws.com/" + bucket + "/" + encodedKey;
    }

    private ImageFormat detectFormat(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && bytes[4] == 0x0d && bytes[5] == 0x0a && bytes[6] == 0x1a && bytes[7] == 0x0a) {
            return new ImageFormat("png", "image/png");
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
                && (bytes[2] & 0xff) == 0xff) {
            return new ImageFormat("jpg", "image/jpeg");
        }
        if (bytes.length >= 12 && asciiEquals(bytes, 0, "RIFF") && asciiEquals(bytes, 8, "WEBP")) {
            return new ImageFormat("webp", "image/webp");
        }
        return null;
    }

    private boolean asciiEquals(byte[] bytes, int offset, String expected) {
        for (int index = 0; index < expected.length(); index++) {
            if (bytes[offset + index] != expected.charAt(index)) {
                return false;
            }
        }
        return true;
    }

    public record StoredImage(String objectKey, String publicUrl) {
    }

    private record ImageFormat(String extension, String contentType) {
    }
}
