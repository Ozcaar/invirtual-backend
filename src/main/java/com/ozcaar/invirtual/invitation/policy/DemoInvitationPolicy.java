package com.ozcaar.invirtual.invitation.policy;

import java.time.LocalDateTime;

import com.ozcaar.invirtual.invitation.model.InvitationModel;

public class DemoInvitationPolicy implements InvitationPolicy {

    public static final int MAX_PEOPLE = 50;
    public static final int DURATION_DAYS = 3;

    private final LocalDateTime publicationTime;

    public DemoInvitationPolicy() {
        this(null);
    }

    public DemoInvitationPolicy(LocalDateTime publicationTime) {
        this.publicationTime = publicationTime;
    }

    @Override
    public void apply(InvitationModel inv) {
        inv.setIsDemo(true);
        inv.setMaxPeople(MAX_PEOPLE);
        inv.setLimitDate((publicationTime == null ? LocalDateTime.now() : publicationTime).plusDays(DURATION_DAYS));
    }
}
