package com.ozcaar.invirtual.invitation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "invitation_type")
public class InvitationTypeModel {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer invitationTypeId;

    @Column(unique = true, nullable = false)
    private String name;

    @Column(nullable = true)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "content_contract_code", length = 80, updatable = false)
    private String contentContractCode;

    @Column(name = "content_contract_version", updatable = false)
    private Integer contentContractVersion;

    public String getContentContractCode() {
        return contentContractCode;
    }

    public Integer getContentContractVersion() {
        return contentContractVersion;
    }

    // Getters & setters

    public Integer getInvitationTypeId() {
        return invitationTypeId;
    }

    public void setInvitationTypeId(Integer invitationTypeId) {
        this.invitationTypeId = invitationTypeId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
