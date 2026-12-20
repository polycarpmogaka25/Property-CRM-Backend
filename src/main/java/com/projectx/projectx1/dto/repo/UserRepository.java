package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findAllByRole(UserRole role);

    List<User> findAllByEnabledTrue();
}