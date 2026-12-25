package com.expirytrack.model;

import jakarta.persistence.*;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;

@Entity
@Table(name = "shop_notes")
public class ShopNote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate noteDate;
    private String title;
    private String noteType = "FUTURE"; // FUTURE, RECEIVED, TASK
    private boolean done = false;

    public ShopNote() {}

    public ShopNote(Long userId, LocalDate noteDate, String title, String noteType) {
        this.userId = userId;
        this.noteDate = noteDate;
        this.title = title;
        this.noteType = noteType;
    }

    public Long getId() { return id; }               public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }       public void setUserId(Long userId) { this.userId = userId; }
    public LocalDate getNoteDate() { return noteDate; } public void setNoteDate(LocalDate d) { this.noteDate = d; }
    public String getTitle() { return title; }         public void setTitle(String title) { this.title = title; }
    public String getNoteType() { return noteType; }   public void setNoteType(String t) { this.noteType = t; }
    public boolean isDone() { return done; }           public void setDone(boolean done) { this.done = done; }
}
