package com.example.taskmanager.client;

import com.example.taskmanager.config.FeignClientConfig;
import com.example.taskmanager.dto.ProvisionUserRequest;
import com.example.taskmanager.dto.ProvisionUserResponse;
import com.example.taskmanager.dto.UserDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * OpenFeign Client for Synchronous Inter-Microservice Communication
 * Communicates directly with auth-service.
 * Secured via FeignClientConfig RequestInterceptor passing X-Internal-Service-Key.
 */
@FeignClient(
        name = "auth-service",
        url = "${app.services.auth-url:https://auth-service-v3f4.onrender.com}",
        configuration = FeignClientConfig.class
)
public interface AuthServiceClient {

    @GetMapping("/api/auth/internal/users/{email}")
    UserDto getUserByEmail(@PathVariable("email") String email);

    @GetMapping("/api/auth/internal/users/by-id/{id}")
    UserDto getUserById(@PathVariable("id") Long id);

    @PostMapping("/api/auth/internal/users/provision")
    ProvisionUserResponse provisionUser(@RequestBody ProvisionUserRequest request);
}
