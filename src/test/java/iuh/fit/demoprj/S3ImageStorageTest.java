package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

import iuh.fit.demoprj.storage.S3ImageStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@ExtendWith(MockitoExtension.class)
class S3ImageStorageTest {
    @Mock
    private S3Client s3;

    @Test
    void uploadUsesDetectedImageContentTypeAndReturnsPublicRegionalUrl() {
        S3ImageStorage storage = new S3ImageStorage(s3, "homegear-images", "ap-southeast-1");
        MockMultipartFile file = new MockMultipartFile("images", "fake.jpg", "image/jpeg",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a});

        S3ImageStorage.StoredImage stored = storage.uploadProductImage(12L, file);

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(request.capture(), any(RequestBody.class));
        assertEquals("image/png", request.getValue().contentType());
        assertEquals("homegear-images", request.getValue().bucket());
        assertTrue(stored.objectKey().matches("products/12/[0-9a-f-]+\\.png"));
        assertTrue(stored.publicUrl().startsWith("https://s3.ap-southeast-1.amazonaws.com/homegear-images/"));
    }

    @Test
    void uploadRejectsFilesThatAreNotSupportedImageBytes() {
        S3ImageStorage storage = new S3ImageStorage(s3, "homegear-images", "ap-southeast-1");
        MockMultipartFile file = new MockMultipartFile("images", "photo.png", "image/png",
                "not really an image".getBytes());

        assertThrows(IllegalArgumentException.class, () -> storage.uploadProductImage(12L, file));
    }
}
