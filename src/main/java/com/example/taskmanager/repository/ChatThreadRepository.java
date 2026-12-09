package com.example.taskmanager.repository;

import com.example.taskmanager.entity.ChatThread;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatThreadRepository extends JpaRepository<ChatThread, Long> {
    Optional<ChatThread> findByParticipantEmail(String participantEmail);
    List<ChatThread> findAllByOrderByLastMessageAtDesc();
}
