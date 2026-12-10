package com.example.taskmanager.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "grievances", indexes = {
        @Index(name = "idx_grievance_email", columnList = "user_email"),
        @Index(name = "idx_grievance_status", columnList = "status"),
        @Index(name = "idx_grievance_created", columnList = "created_at")
})
public class Grievance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grievance_code", nullable = false, unique = true, length = 32)
    private String grievanceCode;

    @Column(name = "user_name", nullable = false, length = 120)
    private String userName;

    @Column(name = "user_email", nullable = false, length = 190)
    private String userEmail;

    @Column(name = "category", nullable = false, length = 80)
    private String category = "General";

    @Column(name = "subject", nullable = false, length = 200)
    private String subject;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "location_info", length = 500)
    private String locationInfo;

    @Column(name = "ip_details", length = 500)
    private String ipDetails;

    @Column(name = "system_details", columnDefinition = "TEXT")
    private String systemDetails;

    @Column(name = "status", nullable = false, length = 24)
    private String status = "OPEN";

    @Column(name = "admin_reply", columnDefinition = "TEXT")
    private String adminReply;

    @Column(name = "replied_by_email", length = 190)
    private String repliedByEmail;

    @Column(name = "replied_at")
    private Instant repliedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null || status.isBlank()) status = "OPEN";
        if (category == null || category.isBlank()) category = "General";
        if (userEmail != null) userEmail = userEmail.trim().toLowerCase();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getGrievanceCode() { return grievanceCode; }
    public void setGrievanceCode(String grievanceCode) { this.grievanceCode = grievanceCode; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLocationInfo() { return locationInfo; }
    public void setLocationInfo(String locationInfo) { this.locationInfo = locationInfo; }
    public String getIpDetails() { return ipDetails; }
    public void setIpDetails(String ipDetails) { this.ipDetails = ipDetails; }
    public String getSystemDetails() { return systemDetails; }
    public void setSystemDetails(String systemDetails) { this.systemDetails = systemDetails; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getAdminReply() { return adminReply; }
    public void setAdminReply(String adminReply) { this.adminReply = adminReply; }
    public String getRepliedByEmail() { return repliedByEmail; }
    public void setRepliedByEmail(String repliedByEmail) { this.repliedByEmail = repliedByEmail; }
    public Instant getRepliedAt() { return repliedAt; }
    public void setRepliedAt(Instant repliedAt) { this.repliedAt = repliedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
