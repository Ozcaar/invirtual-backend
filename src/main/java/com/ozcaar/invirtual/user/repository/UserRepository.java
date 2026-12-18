package com.ozcaar.invirtual.user.repository;

import java.util.Optional;

import org.springframework.data.repository.CrudRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ozcaar.invirtual.user.model.UserModel;

import jakarta.persistence.LockModeType;

@Repository
public interface UserRepository extends CrudRepository<UserModel, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserModel u where u.userId = :userId")
    Optional<UserModel> findForPublication(@Param("userId") Integer userId);

    public abstract Optional<UserModel> findBySupabaseId(String supabaseId);

    public abstract Optional<UserModel> findByEmail(String email);
}
