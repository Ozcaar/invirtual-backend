package com.ozcaar.invirtual.invitation.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ozcaar.invirtual.invitation.model.InvitationModel;

@Repository
public interface InvitationRepository extends JpaRepository<InvitationModel, UUID> {
       public abstract Optional<InvitationModel> findByName(String name);

       @Query("SELECT i FROM InvitationModel i WHERE i.invitationUuid = :uuid")
       Optional<InvitationModel> findByUUID(@Param("uuid") UUID uuid);

       @Query("""
                     select ui.invitation from UserInvitationModel ui
                     where ui.user.userId = :userId
                       and ui.invitation.sourceDraftUuid = :draftId
                     """)
       Optional<InvitationModel> findPublication(@Param("userId") Integer userId, @Param("draftId") UUID draftId);

}
