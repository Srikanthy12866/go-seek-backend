package com.example.taskmanager.repository;

import com.example.taskmanager.entity.ContactMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
    List<ContactMessage> findAllByOrderByCreatedAtDesc();
    long deleteByEmailIgnoreCase(String email);
}
