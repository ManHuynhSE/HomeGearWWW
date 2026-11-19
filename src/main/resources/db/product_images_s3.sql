-- Apply once before starting a production deployment with DDL_AUTO=validate.
ALTER TABLE product_images
    ADD COLUMN object_key VARCHAR(500) NULL,
    ADD COLUMN is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN display_order INT NOT NULL DEFAULT 0;

-- Preserve the existing products.image_url values as the primary gallery image.
INSERT INTO product_images (
    product_id, image_url, image_attribution, image_source_url,
    object_key, is_primary, display_order
)
SELECT p.id, p.image_url, p.image_attribution, p.image_source_url,
       NULL, TRUE, 0
FROM products p
WHERE p.image_url IS NOT NULL
  AND TRIM(p.image_url) <> ''
  AND NOT EXISTS (
      SELECT 1
      FROM product_images pi
      WHERE pi.product_id = p.id
        AND pi.image_url = p.image_url
  );

UPDATE product_images pi
JOIN products p ON p.id = pi.product_id
SET pi.is_primary = (pi.image_url = p.image_url),
    pi.display_order = CASE WHEN pi.image_url = p.image_url THEN 0 ELSE pi.id END;
