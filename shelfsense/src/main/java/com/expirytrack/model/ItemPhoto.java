package com.expirytrack.model;

import jakarta.persistence.*;

// One small picture per item, kept in the database so it is still there after the host restarts.
@Entity
@Table(name = "item_photos")
public class ItemPhoto {
    @Id
    private Long itemId;
    private String contentType;
    @Column(name = "image_data", length = 1000000)
    private byte[] data;

    public ItemPhoto() {}
    public ItemPhoto(Long itemId, String contentType, byte[] data) {
        this.itemId = itemId;
        this.contentType = contentType;
        this.data = data;
    }

    public Long getItemId() { return itemId; }
    public String getContentType() { return contentType; }
    public byte[] getData() { return data; }
}
