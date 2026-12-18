package com.upifraud.detector.service;

import com.upifraud.detector.domain.UserEntity;
import com.upifraud.detector.dto.Dtos.LoginRequest;
import com.upifraud.detector.dto.Dtos.LoginResponse;
import com.upifraud.detector.dto.Dtos.UserDto;
import com.upifraud.detector.repository.UserRepository;
import com.upifraud.detector.security.JwtService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class AuthService {

    // Compared against when the user does not exist, so "unknown user" and
    // "wrong password" take the same time (no username enumeration by timing).
    private static final String DUMMY_HASH = "$2a$10$Pd.ekMkGg9wGA9UBz9dVVuAdEBfeOb5T3kVZACkU7To3vNBTqVffe";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.clock = clock;
    }

    @Transactional
    public LoginResponse login(LoginRequest req) {
        UserEntity user = users.findByUsername(req.username()).orElse(null);
        String hash = user != null ? user.getPasswordHash() : DUMMY_HASH;
        boolean ok = encoder.matches(req.password(), hash);
        if (user == null || !ok || !user.isEnabled()) {
            throw new BadCredentialsException("bad credentials");   // same message for every case
        }
        user.recordLogin(clock.instant());
        JwtService.Token token = jwt.issue(user);
        return new LoginResponse(token.value(), token.expiresAt(), toDto(user));
    }

    @Transactional(readOnly = true)
    public UserDto me(String username) {
        return users.findByUsername(username).map(AuthService::toDto)
                .orElseThrow(() -> new BadCredentialsException("unknown user"));
    }

    static UserDto toDto(UserEntity u) {
        return new UserDto(u.getUsername(), u.getFullName(), u.getRole().name());
    }
}
