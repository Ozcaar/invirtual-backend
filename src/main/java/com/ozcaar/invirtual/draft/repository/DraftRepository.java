package com.ozcaar.invirtual.draft.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.ozcaar.invirtual.draft.model.DraftModel;

import jakarta.persistence.LockModeType;

public interface DraftRepository extends JpaRepository<DraftModel, UUID> {
    Optional<DraftModel> findByUser_UserId(Integer userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DraftModel> findByIdAndUser_UserId(UUID id, Integer userId);
}
