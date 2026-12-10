package com.example.taskmanager.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "chat_threads", indexes = {
        @Index(name = "idx_chat_thread_email", columnList = "participant_email"),
        @Index(name = "idx_chat_thread_last_msg", columnList = "last_message_at")
})
public class ChatThread {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "participant_email", nullable = false, unique = true, length = 190)
    private String participantEmail;

    @Column(name = "participant_name", length = 120)
    private String participantName;

    @Column(name = "participant_user_id")
    private Long participantUserId;

    @Column(name = "participant_created_at")
    private Instant participantCreatedAt;

    @Column(name = "key_fingerprint", length = 32)
    private String keyFingerprint;

    @Column(name = "unread_by_admin")
    private Integer unreadByAdmin = 0;

    @Column(name = "unread_by_user")
    private Integer unreadByUser = 0;

    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deleted_by_admin")
    private Boolean deletedByAdmin = false;

    @Column(name = "deleted_by_admin_at")
    private Instant deletedByAdminAt;

    @Column(name = "permanent_delete_at")
    private Instant permanentDeleteAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (lastMessageAt == null) lastMessageAt = now;
        if (unreadByAdmin == null) unreadByAdmin = 0;
        if (unreadByUser == null) unreadByUser = 0;
        if (deletedByAdmin == null) deletedByAdmin = false;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getParticipantEmail() { return participantEmail; }
    public void setParticipantEmail(String participantEmail) { this.participantEmail = participantEmail; }
    public String getParticipantName() { return participantName; }
    public void setParticipantName(String participantName) { this.participantName = participantName; }
    public Long getParticipantUserId() { return participantUserId; }
    public void setParticipantUserId(Long participantUserId) { this.participantUserId = participantUserId; }
    public Instant getParticipantCreatedAt() { return participantCreatedAt; }
    public void setParticipantCreatedAt(Instant participantCreatedAt) { this.participantCreatedAt = participantCreatedAt; }
    public String getKeyFingerprint() { return keyFingerprint; }
    public void setKeyFingerprint(String keyFingerprint) { this.keyFingerprint = keyFingerprint; }
    public int getUnreadByAdmin() { return unreadByAdmin != null ? unreadByAdmin : 0; }
    public void setUnreadByAdmin(Integer unreadByAdmin) { this.unreadByAdmin = unreadByAdmin != null ? unreadByAdmin : 0; }
    public int getUnreadByUser() { return unreadByUser != null ? unreadByUser : 0; }
    public void setUnreadByUser(Integer unreadByUser) { this.unreadByUser = unreadByUser != null ? unreadByUser : 0; }
    public Instant getLastMessageAt() { return lastMessageAt; }
    public void setLastMessageAt(Instant lastMessageAt) { this.lastMessageAt = lastMessageAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public boolean isDeletedByAdmin() { return Boolean.TRUE.equals(deletedByAdmin); }
    public void setDeletedByAdmin(Boolean deletedByAdmin) { this.deletedByAdmin = Boolean.TRUE.equals(deletedByAdmin); }
    public Instant getDeletedByAdminAt() { return deletedByAdminAt; }
    public void setDeletedByAdminAt(Instant deletedByAdminAt) { this.deletedByAdminAt = deletedByAdminAt; }
    public Instant getPermanentDeleteAt() { return permanentDeleteAt; }
    public void setPermanentDeleteAt(Instant permanentDeleteAt) { this.permanentDeleteAt = permanentDeleteAt; }
}
