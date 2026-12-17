package com.example.gromedia.controller;

import com.example.gromedia.dto.AuthResponse;
import com.example.gromedia.dto.LoginRequest;
import com.example.gromedia.dto.RegisterRequest;
import com.example.gromedia.model.User;
import com.example.gromedia.repository.UserRepository;
import com.example.gromedia.security.JwtService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.security.PublicKey;
import java.time.OffsetDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository userRepository;
    private final PasswordEncoder encoder;
    private final JwtService jwtService;
    private final long expiresInMs;

    public AuthController(UserRepository userRepository,
                          PasswordEncoder encoder,
                          JwtService jwtService,
                          @Value("${app.jwt.expiration-ms}") long expiresInMs) {
        this.userRepository = userRepository;
        this.encoder = encoder;
        this.jwtService = jwtService;
        this.expiresInMs = expiresInMs;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req){
        if (userRepository.existsByUsername(req.username())){
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "username already exists"));
        }

        if (userRepository.existsByEmail(req.email())){
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "email already exists"));
        }

        User u = new User();
        u.setUsername(req.username());
        u.setEmail(req.email());
        u.setPasswordHash(encoder.encode(req.password()));
        u.setRole("ROLE_USER");
        u.setCreatedAt(OffsetDateTime.now());
        userRepository.save(u);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", u.getId(), "username", u.getUsername()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody RegisterRequest req){
        User user = userRepository.findByUsername(req.username()).orElse(null);
        if (user == null || !encoder.matches(req.password(), user.getPasswordHash())){
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "bad credentials"));
        }
        String token = jwtService.generate(user);
        return ResponseEntity.ok(new AuthResponse(
                token,
                "Bearer",
                expiresInMs,
                new AuthResponse.UserDto(user.getId(), user.getUsername(), user.getEmail(), user.getRole())
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication auth){
        if (auth == null || auth.getName() == null){
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "not authenticated"));
        }

        User user = userRepository.findByUsername(auth.getName()).orElse(null);
        if (user == null){
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(new AuthResponse.UserDto(
                user.getId(), user.getUsername(), user.getEmail(), user.getRole()
        ));
    }
}
