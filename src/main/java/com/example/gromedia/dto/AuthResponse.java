package com.example.gromedia.dto;

public record AuthResponse (
        String token,
        String tokenType,
        long expiresInMs,
        UserDto user
) {
    public record UserDto(Long id, String username, String email, String role){}
}
