package com.indianmealplanner.user.service;

import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.user.dto.UserProfileResponse;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.repository.UserRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User account query and creation operations shared across auth and household modules.
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserProfileResponse getProfile(Long userId) {
        User user = getRequiredUser(userId);
        return toProfileResponse(user);
    }

    public User getRequiredUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    public Optional<User> findActiveById(Long userId) {
        return userRepository.findById(userId).filter(User::isEnabled);
    }

    public Optional<User> findByEmail(String rawEmail) {
        return userRepository.findByEmail(User.normalizeEmail(rawEmail));
    }

    public boolean existsByEmail(String rawEmail) {
        return userRepository.existsByEmail(User.normalizeEmail(rawEmail));
    }

    @Transactional
    public User createUser(String rawEmail, String passwordHash, String fullName) {
        User user = new User(rawEmail, passwordHash, fullName);
        return userRepository.save(user);
    }

    public UserProfileResponse toProfileResponse(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getCreatedAt());
    }
}

