package com.example.taskmanager.repository;

import com.example.taskmanager.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByThreadIdOrderByCreatedAtAsc(Long threadId);
    void deleteByThreadId(Long threadId);
    void deleteBySenderEmailIgnoreCase(String senderEmail);
}
