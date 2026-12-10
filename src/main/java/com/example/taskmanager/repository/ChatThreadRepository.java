package com.example.taskmanager.repository;

import com.example.taskmanager.entity.ChatThread;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ChatThreadRepository extends JpaRepository<ChatThread, Long> {
    Optional<ChatThread> findByParticipantEmail(String participantEmail);
    Optional<ChatThread> findByParticipantEmailIgnoreCase(String participantEmail);
    List<ChatThread> findAllByOrderByLastMessageAtDesc();
    List<ChatThread> findByDeletedByAdminFalseOrDeletedByAdminIsNullOrderByLastMessageAtDesc();
    List<ChatThread> findByDeletedByAdminTrueAndPermanentDeleteAtBefore(Instant cutoff);
}
