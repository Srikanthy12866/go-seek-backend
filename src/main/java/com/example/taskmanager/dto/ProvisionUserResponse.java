package com.example.taskmanager.dto;

public record ProvisionUserResponse(
        boolean created,
        String temporaryPassword,
        UserDto user
) {}
