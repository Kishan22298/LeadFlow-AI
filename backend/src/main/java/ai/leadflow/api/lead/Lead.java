package ai.leadflow.api.lead;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "lead_record",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_lead_institution_id",
            columnNames = {"institution_id", "id"}
        ),
        @UniqueConstraint(
            name = "uq_lead_active_phone",
            columnNames = {"institution_id", "active_phone_e164"}
        )
    }
)
public class Lead {

    @Id
    @Column(name = "id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String id;

    @Column(name = "institution_id", nullable = false,
            length = 36, columnDefinition = "CHAR(36)")
    private String institutionId;

    @Column(name = "phone_e164", nullable = false, length = 16)
    private String phoneE164;

    @Column(name = "active_phone_e164", length = 16)
    private String activePhoneE164;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(name = "email", length = 254)
    private String email;

    @Column(name = "preferred_language", length = 40)
    private String preferredLanguage;

    @Column(name = "source", nullable = false, length = 40)
    private String source = "OTHER";

    @Column(name = "lead_status", nullable = false, length = 30)
    private String leadStatus = "NEW";

    @Column(name = "retention_status", nullable = false, length = 30)
    private String retentionStatus = "ACTIVE";

    @Column(name = "lead_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal leadScore = BigDecimal.ZERO;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_by_admin_id",
            length = 36, columnDefinition = "CHAR(36)")
    private String createdByAdminId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Lead() {
        // Required by JPA.
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        if (createdAt == null) {
            createdAt = now;
        }

        if (updatedAt == null) {
            updatedAt = now;
        }

        if (leadScore == null) {
            leadScore = BigDecimal.ZERO;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getInstitutionId() {
        return institutionId;
    }

    public void setInstitutionId(String institutionId) {
        this.institutionId = institutionId;
    }

    public String getPhoneE164() {
        return phoneE164;
    }

    public void setPhoneE164(String phoneE164) {
        this.phoneE164 = phoneE164;
    }

    public String getActivePhoneE164() {
        return activePhoneE164;
    }

    public void setActivePhoneE164(String activePhoneE164) {
        this.activePhoneE164 = activePhoneE164;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getLeadStatus() {
        return leadStatus;
    }

    public void setLeadStatus(String leadStatus) {
        this.leadStatus = leadStatus;
    }

    public String getRetentionStatus() {
        return retentionStatus;
    }

    public void setRetentionStatus(String retentionStatus) {
        this.retentionStatus = retentionStatus;
    }

    public BigDecimal getLeadScore() {
        return leadScore;
    }

    public void setLeadScore(BigDecimal leadScore) {
        this.leadScore = leadScore;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getCreatedByAdminId() {
        return createdByAdminId;
    }

    public void setCreatedByAdminId(String createdByAdminId) {
        this.createdByAdminId = createdByAdminId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}